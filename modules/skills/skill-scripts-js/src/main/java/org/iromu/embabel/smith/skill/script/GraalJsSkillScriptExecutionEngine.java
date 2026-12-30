/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.script;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import com.embabel.agent.skills.script.ScriptArtifact;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.ResourceLimits;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs the guest script inside the host JVM; Embabel's own engines refuse or leave it.
 *
 * @author Ivan Rodriguez
 */
public final class GraalJsSkillScriptExecutionEngine implements SkillScriptExecutionEngine {

	/** The engine's identity in a report. */
	public static final String NAME = "graaljs-in-jvm";

	/** Default wall-clock limit for one script run. */
	public static final long DEFAULT_TIMEOUT_MILLIS = 5_000L;

	/**
	 * Default guest statement count — the deterministic sibling of the wall-clock limit,
	 * and the one that holds on a loaded machine.
	 */
	public static final long DEFAULT_STATEMENT_LIMIT = 25_000_000L;

	/**
	 * Default cap on captured stdout plus stderr per run, so a script cannot flood a
	 * prompt.
	 */
	public static final int DEFAULT_MAX_OUTPUT_CHARS = 100_000;

	/** Default cap on the size of a script this engine is willing to read. */
	public static final long DEFAULT_MAX_SCRIPT_BYTES = 512_000L;

	/**
	 * Defined guest-side so the only host object reachable from guest code is
	 * {@link Bridge}; a CLI's surface, not Node's.
	 */
	private static final String BASE_PROLOGUE = """
			globalThis.process = {
			  argv: args,
			  env: {},
			  exit: (code) => __bridge.exit(code),
			};
			globalThis.readFile = (name) => __bridge.readFile(name);
			globalThis.writeFile = (name, content) => __bridge.writeFile(name, content);
			""";

	/**
	 * The resolved value is a plain guest object shaped like a {@code Response}, so
	 * {@code await fetch(...)} and {@code response.json()} behave as a script expects.
	 */
	private static final String FETCH_PROLOGUE = """
			globalThis.fetch = (url, options) => new Promise((resolve, reject) => {
			  const method = (options && options.method) ? String(options.method).toUpperCase() : 'GET';
			  const headers = (options && options.headers) ? JSON.stringify(options.headers) : '{}';
			  const body = (options && options.body !== undefined && options.body !== null) ? String(options.body) : null;
			  let result;
			  try {
			    result = __bridge.fetch(String(url), method, headers, body);
			  }
			  catch (e) {
			    reject(e);
			    return;
			  }
			  resolve({
			    ok: result.getStatus() >= 200 && result.getStatus() < 300,
			    status: result.getStatus(),
			    statusText: result.getStatusText(),
			    text: () => Promise.resolve(result.getBody()),
			    json: () => Promise.resolve(JSON.parse(result.getBody())),
			  });
			});
			""";

	/** The per-request ceiling a host-carried {@code fetch} is allowed to spend. */
	private static final Duration FETCH_TIMEOUT = Duration.ofSeconds(10);

	/** How long a {@code fetch} may spend establishing the connection alone. */
	private static final Duration FETCH_CONNECT_TIMEOUT = Duration.ofSeconds(5);

	private static final ObjectMapper HEADER_MAPPER = new ObjectMapper();

	private static final Set<ScriptLanguage> SUPPORTED = Set.of(ScriptLanguage.JAVASCRIPT);

	private final long timeoutMillis;

	private final long statementLimit;

	private final int maxOutputChars;

	private final long maxScriptBytes;

	private final Path workDir;

	/**
	 * Lower-cased, trimmed, empty entries dropped; empty means no {@code fetch} at all.
	 */
	private final Set<String> allowedFetchDomains;

	private final HttpClient httpClient;

	public GraalJsSkillScriptExecutionEngine(long timeoutMillis, long statementLimit, int maxOutputChars,
			long maxScriptBytes, Path workDir) {
		this(timeoutMillis, statementLimit, maxOutputChars, maxScriptBytes, workDir, Set.of());
	}

	/**
	 * A {@code statementLimit} of {@code 0} disables the statement bound and leaves the
	 * watchdog the only one.
	 */
	public GraalJsSkillScriptExecutionEngine(long timeoutMillis, long statementLimit, int maxOutputChars,
			long maxScriptBytes, Path workDir, Set<String> allowedFetchDomains) {
		this.timeoutMillis = timeoutMillis;
		this.statementLimit = statementLimit;
		this.maxOutputChars = maxOutputChars;
		this.maxScriptBytes = maxScriptBytes;
		this.workDir = workDir;
		this.allowedFetchDomains = (allowedFetchDomains != null) ? allowedFetchDomains.stream()
			.map((d) -> d.trim().toLowerCase(Locale.ROOT))
			.filter((d) -> !d.isEmpty())
			.collect(Collectors.toUnmodifiableSet()) : Set.of();
		this.httpClient = HttpClient.newBuilder().connectTimeout(FETCH_CONNECT_TIMEOUT).build();
	}

	/**
	 * Create an engine with the default limits, the system temp directory as the parent
	 * of each run's output directory, and no {@code fetch}.
	 */
	public GraalJsSkillScriptExecutionEngine() {
		this(DEFAULT_TIMEOUT_MILLIS, DEFAULT_STATEMENT_LIMIT, DEFAULT_MAX_OUTPUT_CHARS, DEFAULT_MAX_SCRIPT_BYTES,
				Path.of(System.getProperty("java.io.tmpdir")), Set.of());
	}

	@Override
	public Set<ScriptLanguage> supportedLanguages() {
		return SUPPORTED;
	}

	@Override
	public ScriptExecutionResult.Denied validate(SkillScript script) {
		if (!SUPPORTED.contains(script.getLanguage())) {
			return new ScriptExecutionResult.Denied(
					NAME + " runs JavaScript only; this script is " + script.getLanguage());
		}
		Path path = script.getScriptPath();
		if (!Files.isRegularFile(path)) {
			return new ScriptExecutionResult.Denied("Script not found: " + path);
		}
		try {
			long size = Files.size(path);
			if (size > this.maxScriptBytes) {
				return new ScriptExecutionResult.Denied(
						"Script is " + size + " bytes, over the " + this.maxScriptBytes + " byte limit");
			}
		}
		catch (IOException ex) {
			return new ScriptExecutionResult.Denied("Could not stat script " + path + ": " + ex.getMessage());
		}
		return null;
	}

	@Override
	public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
			List<? extends Path> inputFiles) {
		ScriptExecutionResult.Denied denied = validate(script);
		if (denied != null) {
			return denied;
		}

		String source;
		try {
			source = Files.readString(script.getScriptPath(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			return ScriptExecutionResults.failure("Could not read script: " + ex.getMessage(), "", 1, false, 0L);
		}

		Path outputDir = createOutputDir(script);
		// One budget across both streams: the documented cap is on the combined
		// captured output, so two independent caps would each retain the full amount.
		OutputBudget budget = new OutputBudget(this.maxOutputChars);
		CappedOutputStream stdout = new CappedOutputStream(budget);
		CappedOutputStream stderr = new CappedOutputStream(budget);
		Bridge bridge = new Bridge(script.getBasePath(), inputFiles, outputDir);
		AtomicBoolean timedOut = new AtomicBoolean();

		Context.Builder builder = Context.newBuilder("js")
			.option("engine.WarnInterpreterOnly", "false")
			.allowHostAccess(HostAccess.EXPLICIT)
			.allowHostClassLookup((name) -> false)
			.allowCreateThread(false)
			.allowNativeAccess(false)
			.allowCreateProcess(false)
			.allowEnvironmentAccess(EnvironmentAccess.NONE)
			.allowIO(false)
			.out(stdout)
			.err(stderr);
		if (this.statementLimit > 0) {
			builder.resourceLimits(ResourceLimits.newBuilder().statementLimit(this.statementLimit, null).build());
		}

		long started = System.nanoTime();
		Context context = builder.build();
		Thread watchdog = startWatchdog(context, timedOut);
		int exitCode = 0;
		try {
			bind(context, args, stdin, bridge);
			context.eval(Source.newBuilder("js", prologue(), "skill-prologue.js").build());
			Value result = context.eval(scriptSource(script, source));
			if (result.isNumber() && result.fitsInInt() && result.asInt() != 0) {
				// A script's last expression doubles as its exit code, the way a CLI's
				// does.
				exitCode = result.asInt();
			}
		}
		catch (PolyglotException ex) {
			ScriptExit exit = scriptExit(ex);
			if (exit != null) {
				exitCode = exit.getCode();
			}
			else {
				long took = elapsed(started);
				// The statement limit cancels the execution too, so it has to be tested
				// before the watchdog's own cancellation or it would be reported as time.
				if (ex.isResourceExhausted()) {
					return ScriptExecutionResults.failure(
							"Script exceeded the statement limit of " + this.statementLimit + ": " + ex.getMessage(),
							stderr.text(), null, true, took);
				}
				if (timedOut.get() || ex.isCancelled()) {
					return ScriptExecutionResults.failure("Script exceeded the " + this.timeoutMillis + "ms time limit",
							stderr.text(), null, true, took);
				}
				return ScriptExecutionResults.failure(describe(ex), stderr.text(), 1, false, took);
			}
		}
		catch (IOException ex) {
			return ScriptExecutionResults.failure("Could not compile " + script.getFileName() + ": " + ex.getMessage(),
					stderr.text(), 1, false, elapsed(started));
		}
		catch (RuntimeException ex) {
			return ScriptExecutionResults.failure(ex.toString(), stderr.text(), 1, false, elapsed(started));
		}
		finally {
			watchdog.interrupt();
			closeQuietly(context);
			stdout.closeQuietly();
			stderr.closeQuietly();
		}

		int reported = (bridge.requestedExitCode >= 0) ? bridge.requestedExitCode : exitCode;
		return ScriptExecutionResults.success(stdout.text(), stderr.text(), reported, elapsed(started),
				collectArtifacts(outputDir));
	}

	/**
	 * The prologue for this engine: the CLI-shaped globals always, {@code fetch} only
	 * when an allowed-domain list was supplied.
	 * @return the prologue source to evaluate before the script body
	 */
	private String prologue() {
		return this.allowedFetchDomains.isEmpty() ? BASE_PROLOGUE : BASE_PROLOGUE + FETCH_PROLOGUE;
	}

	private void bind(Context context, List<String> args, String stdin, Bridge bridge) {
		Value bindings = context.getBindings("js");
		// Built guest-side so the script receives a real JS array rather than a host list
		// proxy: `args.join(',')` has to work, and on a proxy it does not.
		Value push = context.eval("js", "(array, value) => { array.push(value); return array; }");
		Value guestArgs = context.eval("js", "[]");
		for (String arg : (args != null) ? args : List.<String>of()) {
			guestArgs = push.execute(guestArgs, arg);
		}
		bindings.putMember("args", guestArgs);
		bindings.putMember("stdin", (stdin != null) ? stdin : "");
		bindings.putMember("__bridge", bridge);
	}

	private Thread startWatchdog(Context context, AtomicBoolean timedOut) {
		Thread watchdog = new Thread(() -> {
			try {
				Thread.sleep(this.timeoutMillis);
			}
			catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
				return;
			}
			timedOut.set(true);
			try {
				context.close(true);
			}
			catch (RuntimeException ignored) {
				// Cancelling a context that already finished is expected.
			}
		}, "embabel-smith-skill-script-watchdog");
		watchdog.setDaemon(true);
		watchdog.start();
		return watchdog;
	}

	private static void closeQuietly(Context context) {
		try {
			context.close(false);
		}
		catch (RuntimeException ignored) {
			// A cancelled context throws on close; the run's outcome is already decided.
		}
	}

	/**
	 * An {@code .mjs} file compiles as an ES module; a {@code .js} file as a plain
	 * script, as a CLI file behaves under Node.
	 */
	private static Source scriptSource(SkillScript script, String source) {
		Source.Builder builder = Source.newBuilder("js", source, script.getScriptPath().toString());
		if (script.getFileName().endsWith(".mjs")) {
			builder.mimeType("application/javascript+module");
		}
		try {
			return builder.build();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Could not compile " + script.getFileName() + ": " + ex.getMessage(), ex);
		}
	}

	/**
	 * GraalJS wraps a host exception as a guest error, so an exit can arrive as the cause
	 * or as the exception itself; the whole chain is walked.
	 */
	private static ScriptExit scriptExit(PolyglotException ex) {
		Throwable host = ex.isHostException() ? ex.asHostException() : ex;
		for (Throwable cause = host; cause != null; cause = cause.getCause()) {
			if (cause instanceof ScriptExit exit) {
				return exit;
			}
			if (cause.getCause() == cause) {
				break;
			}
		}
		return null;
	}

	/** A failed script's description is the guest's own message, never a Java stack. */
	private static String describe(PolyglotException ex) {
		String message = ex.getMessage();
		return (message == null || message.isBlank()) ? ex.getClass().getSimpleName() : message;
	}

	private Path createOutputDir(SkillScript script) {
		try {
			String prefix = script.getSkillName() + "-" + script.getFileName().replaceAll("[^A-Za-z0-9._-]", "_") + "-";
			return Files.createTempDirectory(this.workDir, prefix);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to create the artifact output directory: " + ex.getMessage(), ex);
		}
	}

	private static List<ScriptArtifact> collectArtifacts(Path outputDir) {
		if (!Files.isDirectory(outputDir)) {
			return List.of();
		}
		List<ScriptArtifact> artifacts = new ArrayList<>();
		try (var paths = Files.list(outputDir)) {
			for (Path file : paths.filter(Files::isRegularFile).sorted().toList()) {
				artifacts.add(new ScriptArtifact(file.getFileName().toString(), file,
						ScriptArtifact.Companion.inferMimeType(file.getFileName().toString()), Files.size(file),
						UUID.randomUUID().toString(), Instant.now()));
			}
		}
		catch (IOException ex) {
			return List.of();
		}
		return artifacts;
	}

	private static long elapsed(long startedNanos) {
		return (System.nanoTime() - startedNanos) / 1_000_000L;
	}

	/**
	 * Java's {@link HttpClient} does not expose reason phrases; an unknown code becomes
	 * the empty string, which the guest reads as absent.
	 */
	private static String statusText(int statusCode) {
		return switch (statusCode) {
			case 200 -> "OK";
			case 201 -> "Created";
			case 202 -> "Accepted";
			case 204 -> "No Content";
			case 301 -> "Moved Permanently";
			case 302 -> "Found";
			case 304 -> "Not Modified";
			case 400 -> "Bad Request";
			case 401 -> "Unauthorized";
			case 403 -> "Forbidden";
			case 404 -> "Not Found";
			case 408 -> "Request Timeout";
			case 429 -> "Too Many Requests";
			case 500 -> "Internal Server Error";
			case 502 -> "Bad Gateway";
			case 503 -> "Service Unavailable";
			case 504 -> "Gateway Timeout";
			default -> "";
		};
	}

	private static Map<String, String> parseHeaders(String headersJson) {
		if (headersJson == null || headersJson.isBlank()) {
			return Map.of();
		}
		try {
			Map<String, Object> parsed = HEADER_MAPPER.readValue(headersJson,
					HEADER_MAPPER.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
			Map<String, String> headers = new LinkedHashMap<>();
			parsed.forEach((key, value) -> headers.put(key, (value != null) ? String.valueOf(value) : ""));
			return headers;
		}
		catch (JacksonException ex) {
			throw new IllegalArgumentException("fetch: the headers argument is not a JSON object: " + ex.getMessage(),
					ex);
		}
	}

	/**
	 * Carries no stack trace on purpose: an exit is not an error.
	 *
	 * @author Ivan Rodriguez
	 */
	public static final class ScriptExit extends RuntimeException {

		private final int code;

		ScriptExit(int code) {
			super("process.exit(" + code + ")", null, false, false);
			this.code = code;
		}

		/**
		 * The exit code the script asked for.
		 * @return the code passed to {@code process.exit}
		 */
		public int getCode() {
			return this.code;
		}

	}

	/**
	 * The only host object a skill script can reach.
	 *
	 * @author Ivan Rodriguez
	 */
	public final class Bridge {

		private final Path skillFolder;

		private final List<? extends Path> inputFiles;

		private final Path outputDir;

		/**
		 * A {@code process.exit} inside a promise continuation drops its throw with the
		 * job, leaving no exception to read, so the code is recorded here.
		 */
		private int requestedExitCode = -1;

		/**
		 * The skill folder with symlinks resolved; containment decides on the resolved
		 * path, or a link inside the folder reads the file it points at.
		 */
		private final Path realSkillFolder;

		Bridge(Path skillFolder, List<? extends Path> inputFiles, Path outputDir) {
			this.skillFolder = skillFolder.toAbsolutePath().normalize();
			this.realSkillFolder = realPath(this.skillFolder);
			this.inputFiles = (inputFiles != null) ? inputFiles : List.of();
			this.outputDir = outputDir;
		}

		/**
		 * Stop the script with an exit code.
		 * @param code the exit code to report
		 */
		@HostAccess.Export
		public void exit(int code) {
			this.requestedExitCode = code;
			throw new ScriptExit(code);
		}

		/**
		 * Refuses rather than resolves — this is the door a script would use to read the
		 * host's files, so a refusal answers with the list of what was staged.
		 */
		@HostAccess.Export
		public String readFile(String name) {
			Path staged = stagedFile(name);
			if (staged != null) {
				return read(staged, name);
			}
			Path inside = contained(name);
			if (inside != null) {
				return read(inside, name);
			}
			throw new IllegalArgumentException("readFile: '" + name + "' is neither staged for this run "
					+ stagedNames() + " nor inside the skill's own folder");
		}

		@HostAccess.Export
		public void writeFile(String name, String content) {
			String wanted = Path.of(name).getFileName().toString();
			try {
				Files.writeString(this.outputDir.resolve(wanted), content, StandardCharsets.UTF_8);
			}
			catch (IOException ex) {
				throw new IllegalStateException("Could not write " + wanted + ": " + ex.getMessage(), ex);
			}
		}

		/**
		 * Only {@code http} and {@code https} are carried, and a host outside the
		 * allowed-domain list is refused here, before any request leaves the JVM.
		 */
		@HostAccess.Export
		public FetchResponse fetch(String url, String method, String headersJson, String body) {
			URI uri;
			try {
				uri = URI.create(url);
			}
			catch (IllegalArgumentException ex) {
				throw new IllegalArgumentException("fetch: '" + url + "' is not a valid URL", ex);
			}
			String scheme = uri.getScheme();
			if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
				throw new IllegalArgumentException("fetch: only http and https URLs are allowed, got '" + scheme + "'");
			}
			if (!isAllowedFetchDomain(uri.getHost())) {
				throw new SecurityException("fetch: host '" + uri.getHost() + "' is not one of the allowed domains "
						+ GraalJsSkillScriptExecutionEngine.this.allowedFetchDomains
						+ " — this engine's fetch is sandboxed to them");
			}
			HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(FETCH_TIMEOUT);
			for (Map.Entry<String, String> header : parseHeaders(headersJson).entrySet()) {
				request.header(header.getKey(), header.getValue());
			}
			HttpRequest.BodyPublisher publisher = (body != null) ? HttpRequest.BodyPublishers.ofString(body)
					: HttpRequest.BodyPublishers.noBody();
			request.method(method, publisher);
			HttpResponse<String> response;
			try {
				response = GraalJsSkillScriptExecutionEngine.this.httpClient.send(request.build(),
						HttpResponse.BodyHandlers.ofString());
			}
			catch (IOException ex) {
				throw new IllegalStateException(
						"fetch: the request to " + url + " could not be completed: " + ex.getMessage(), ex);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("fetch: the request to " + url + " was interrupted", ex);
			}
			return new FetchResponse(response.statusCode(), statusText(response.statusCode()), response.body());
		}

		boolean isAllowedFetchDomain(String host) {
			if (host == null) {
				return false;
			}
			String lower = host.toLowerCase(Locale.ROOT);
			for (String domain : GraalJsSkillScriptExecutionEngine.this.allowedFetchDomains) {
				if (lower.equals(domain) || lower.endsWith("." + domain)) {
					return true;
				}
			}
			return false;
		}

		private Path stagedFile(String name) {
			String wanted = Path.of(name).getFileName().toString();
			for (Path candidate : this.inputFiles) {
				if (candidate.getFileName().toString().equals(wanted)) {
					return candidate;
				}
			}
			return null;
		}

		private Path contained(String name) {
			Path resolved = this.skillFolder.resolve(name).normalize();
			if (!resolved.startsWith(this.skillFolder) || !Files.isRegularFile(resolved)) {
				return null;
			}
			// A link inside the folder is checked where it lands, not where it is
			// spelled: the resolved path decides, the way CodebaseCorpus.staysInside
			// does.
			Path real = realPath(resolved);
			if ((real == null) || (this.realSkillFolder == null) || !real.startsWith(this.realSkillFolder)) {
				return null;
			}
			return real;
		}

		private static Path realPath(Path path) {
			try {
				return path.toRealPath();
			}
			catch (IOException ex) {
				return null;
			}
		}

		private String read(Path file, String name) {
			try {
				return Files.readString(file, StandardCharsets.UTF_8);
			}
			catch (IOException ex) {
				throw new IllegalStateException("Could not read " + name + ": " + ex.getMessage(), ex);
			}
		}

		private String stagedNames() {
			return this.inputFiles.stream().map((p) -> p.getFileName().toString()).toList().toString();
		}

	}

	/**
	 * The guest's fetch reads only these three accessors.
	 *
	 * @author Ivan Rodriguez
	 */
	public static final class FetchResponse {

		private final int status;

		private final String statusText;

		private final String body;

		FetchResponse(int status, String statusText, String body) {
			this.status = status;
			this.statusText = statusText;
			this.body = body;
		}

		/**
		 * The HTTP status code.
		 * @return the status code
		 */
		@HostAccess.Export
		public int getStatus() {
			return this.status;
		}

		/**
		 * The reason phrase for the status code.
		 * @return the reason phrase
		 */
		@HostAccess.Export
		public String getStatusText() {
			return this.statusText;
		}

		/**
		 * The response body as text.
		 * @return the body
		 */
		@HostAccess.Export
		public String getBody() {
			return this.body;
		}

	}

	/**
	 * The combined output budget: stdout and stderr draw from one pool, so the retained
	 * payload is bounded by {@code maxChars} together, the way the cap is documented.
	 *
	 * @author Ivan Rodriguez
	 */
	static final class OutputBudget {

		private final int maxChars;

		private int retained;

		OutputBudget(int maxChars) {
			this.maxChars = maxChars;
		}

		/**
		 * Claims as much of the remaining budget as the caller asks for.
		 * @return how many bytes the caller may keep from {@code wanted}
		 */
		synchronized int claim(int wanted) {
			int accepted = Math.min(wanted, Math.max(this.maxChars - this.retained, 0));
			this.retained += accepted;
			return accepted;
		}

		int maxChars() {
			return this.maxChars;
		}

	}

	/**
	 * Stops accepting bytes once the shared budget is spent so a script cannot flood the
	 * prompt.
	 *
	 * @author Ivan Rodriguez
	 */
	static final class CappedOutputStream extends OutputStream {

		private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

		private final OutputBudget budget;

		private boolean truncated;

		CappedOutputStream(OutputBudget budget) {
			this.budget = budget;
		}

		@Override
		public synchronized void write(int b) {
			if (this.budget.claim(1) > 0) {
				this.buffer.write(b);
			}
			else {
				this.truncated = true;
			}
		}

		@Override
		public synchronized void write(byte[] bytes, int offset, int length) {
			int accepted = this.budget.claim(length);
			if (accepted > 0) {
				this.buffer.write(bytes, offset, accepted);
			}
			if (accepted < length) {
				this.truncated = true;
			}
		}

		String text() {
			String text = this.buffer.toString(StandardCharsets.UTF_8);
			return this.truncated ? text + "\n... [output truncated at " + this.budget.maxChars() + " chars]" : text;
		}

		void closeQuietly() {
			try {
				this.buffer.close();
			}
			catch (IOException ignored) {
				// ByteArrayOutputStream.close() is a no-op.
			}
		}

	}

}
