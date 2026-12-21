/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.testsupport;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;

/**
 * A stub runtime for the tests: canned JSON routes and buffered SSE streams behind one
 * ephemeral-port HTTP server, standing in for a real runtime's served surface.
 */
public final class StubRuntimeServer implements AutoCloseable {

	private final HttpServer server;

	private final Map<String, String> jsonRoutes = new ConcurrentSkipListMap<>();

	private final Map<String, List<String>> sseBuffers = new ConcurrentHashMap<>();

	// Paths whose stream stays open after its frames replay: the handler parks there
	// instead of returning, standing in for a runtime whose process emits nothing more.
	private final Set<String> sseOpenPaths = ConcurrentHashMap.newKeySet();

	private volatile boolean stopped;

	public StubRuntimeServer() throws IOException {
		this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		// An open SSE stream parks its handler; a real runtime keeps serving while one
		// connector waits, so the pull of a board must not queue behind it.
		this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		this.server.createContext("/", this::handle);
		this.server.start();
	}

	public void serveJson(String path, String body) {
		this.jsonRoutes.put(path, body);
	}

	// The frames replay to every connector, in order, then the stream ends — the buffered
	// stream's replay-and-complete shape in its simplest form.
	public void serveSse(String path, List<String> frames) {
		this.sseBuffers.put(path, frames);
	}

	public void serveSseOpen(String path, List<String> frames) {
		this.sseBuffers.put(path, frames);
		this.sseOpenPaths.add(path);
	}

	public int port() {
		return this.server.getAddress().getPort();
	}

	public String baseUrl() {
		return "http://127.0.0.1:" + port();
	}

	@Override
	public void close() {
		this.stopped = true;
		this.server.stop(0);
	}

	private void park() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!this.stopped && (System.nanoTime() < deadline)) {
			try {
				Thread.sleep(250);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	private void handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		String json = this.jsonRoutes.get(path);
		if (json != null) {
			byte[] body = json.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
			return;
		}
		List<String> frames = this.sseBuffers.get(path);
		if (frames != null) {
			exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				for (String frame : frames) {
					out.write(frame.getBytes(StandardCharsets.UTF_8));
					out.flush();
				}
				if (this.sseOpenPaths.contains(path)) {
					park();
				}
			}
			return;
		}
		exchange.sendResponseHeaders(404, -1);
		exchange.close();
	}

}
