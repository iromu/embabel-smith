/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.skills.support.LoadedSkill;

import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;

// The skills folder the runtime itself scans: embabel-smith.skills-dir names it, and every
// step of every agent this boot ingests is offered what it carries, declared or not. The
// location is a filesystem path, a classpath: location, a file:// location, a git
// repository over http(s), or a skills-lock.json naming pinned commits.
public final class RuntimeSkills {

	/** The reference name the runtime's own skills ride under on the wire. */
	public static final String REFERENCE_NAME = "runtime-skills";

	private static final String CLASSPATH_PREFIX = "classpath:";

	private static final String LOCK_FILE_NAME = "skills-lock.json";

	private final LlmReference reference;

	private final Path folder;

	private final List<String> notes;

	private RuntimeSkills(LlmReference reference, Path folder, List<String> notes) {
		this.reference = reference;
		this.folder = folder;
		this.notes = List.copyOf(notes);
	}

	/**
	 * Scans the skills folder; fetched forms are named in {@link RemoteSkills}.
	 * @param location a path, {@code classpath:} or {@code file://} location, a git
	 * repository over http(s), or a {@code skills-lock.json}; blank falls back to
	 * {@link EmbabelSmithProperties#DEFAULT_SKILLS_DIR}
	 * @param scriptEngine the engine skill scripts run under, null where none run
	 * @return the container to offer, or null where the folder carries nothing
	 */
	public static RuntimeSkills at(String location, SkillScriptExecutionEngine scriptEngine) {
		String place = (location == null || location.isBlank()) ? EmbabelSmithProperties.DEFAULT_SKILLS_DIR
				: location.trim();
		List<String> notes = new ArrayList<>();
		Path folder = folderOf(place, notes);
		if (folder == null) {
			return new RuntimeSkills(null, folder, notes);
		}
		Skills skills;
		try {
			skills = new Skills(REFERENCE_NAME, "Skills carried by the runtime from " + place, List.of())
				.withLocalSkills(folder.toString());
		}
		catch (RuntimeException ex) {
			notes.add("runtime skills: " + place + " was refused by the loader: " + ex.getMessage());
			return new RuntimeSkills(null, folder, notes);
		}
		if (scriptEngine != null) {
			skills = skills.withScriptExecutionEngine(scriptEngine);
		}
		List<LoadedSkill> loaded = skills.getSkills();
		if (loaded.isEmpty()) {
			return new RuntimeSkills(null, folder, notes);
		}
		List<String> names = loaded.stream().map(LoadedSkill::getName).toList();
		notes.add("runtime skills: " + loaded.size() + " carried by " + place + " (" + String.join(", ", names)
				+ "), offered to every step of every agent");
		return new RuntimeSkills(skills, folder, notes);
	}

	/**
	 * The container every step of every agent is offered, or null where the folder
	 * carries nothing to offer.
	 * @return the skills reference, or null
	 */
	public LlmReference reference() {
		return this.reference;
	}

	/**
	 * The folder the loaded skills came from, or null where the runtime carries nothing
	 * to offer: the ingest snapshots it so the runtime's own skills can be answered for.
	 * @return the skills folder, or null
	 */
	public Path folder() {
		return (this.reference != null) ? this.folder : null;
	}

	/**
	 * What the scan has to say about itself: the folder it refused, and the skills it
	 * carries.
	 * @return the report lines
	 */
	public List<String> notes() {
		return this.notes;
	}

	private static Path folderOf(String place, List<String> notes) {
		if (place.startsWith(CLASSPATH_PREFIX)) {
			return classpathFolderOf(place, notes);
		}
		if (place.endsWith(LOCK_FILE_NAME)) {
			return RemoteSkills.lockFolderOf(place, notes);
		}
		if (RemoteSkills.isRemote(place)) {
			return RemoteSkills.remoteFolderOf(place, notes);
		}
		Path folder = place.startsWith("file://") ? unwrapFile(place, notes) : Path.of(place);
		if (folder == null || !Files.exists(folder)) {
			return null;
		}
		if (!Files.isDirectory(folder)) {
			notes.add("runtime skills: " + place + " is not a folder, so no skill is offered from it");
			return null;
		}
		return folder;
	}

	/**
	 * The path a {@code file://} location names, or null where it is not a readable file
	 * URI.
	 */
	static Path unwrapFile(String place, List<String> notes) {
		try {
			return Path.of(URI.create(place));
		}
		catch (RuntimeException ex) {
			notes.add("runtime skills: " + place + " is not a readable file location: " + ex.getMessage());
			return null;
		}
	}

	private static Path classpathFolderOf(String place, List<String> notes) {
		Resource resource = new DefaultResourceLoader().getResource(place);
		if (!resource.exists()) {
			return null;
		}
		try {
			Path folder = resource.getFile().toPath();
			if (!Files.isDirectory(folder)) {
				notes.add("runtime skills: " + place + " is not a folder, so no skill is offered from it");
				return null;
			}
			return folder;
		}
		catch (IOException | IllegalStateException ex) {
			// A classpath location inside an archive has no file form for the loader to
			// read; the refusal is named rather than left as an empty scan.
			notes.add("runtime skills: " + place + " could not be scanned as a folder: " + ex.getMessage());
			return null;
		}
	}

}
