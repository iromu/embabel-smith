/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.Json;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PackMcpServers;
import org.iromu.embabel.smith.specformat.model.PackToolGroups;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.iromu.embabel.smith.specformat.model.SubagentSpec;

/**
 * Validates an agent pack's spec files before deploy.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecValidator {

	/**
	 * Matches a Jinja2 template reference such as {@code {{userInput.content}}} or
	 * {@code {{brief}}}.
	 */
	private static final Pattern PROMPT_REF = Pattern
		.compile("\\{\\{\\s*([a-zA-Z0-9_]+)(?:\\.([a-zA-Z0-9_]+))?\\s*\\}\\}");

	/** The directory an agent spec may carry its Agent Skills in; optional. */
	private static final String SKILLS_DIR = "skills";

	/**
	 * The file that makes a folder under {@code skills/} a skill rather than a directory.
	 */
	private static final String SKILL_FILE = "SKILL.md";

	/**
	 * The top-level keys {@code tool-groups.yml} may carry — the properties of upstream's
	 * {@code ToolGroupsProperties}, which the file mirrors. A key outside the set is a
	 * control the format does not implement, refused the way an unknown step key is.
	 */
	private static final Set<String> TOOL_GROUP_FILE_KEYS = Set.of("includes", "excludes", "version", "lazyInit");

	/** The keys one group declaration inside {@code tool-groups.yml} may carry. */
	private static final Set<String> TOOL_GROUP_DECLARATION_KEYS = Set.of("description", "provider", "tools");

	/**
	 * The top-level keys {@code mcp.json} may carry — the one root key the community's
	 * universal MCP configuration proposal gives the file, which the majority of MCP
	 * clients already use.
	 */
	private static final Set<String> MCP_FILE_KEYS = Set.of("mcpServers");

	/**
	 * The keys one server entry inside {@code mcp.json} may carry. {@code cwd} is
	 * deliberately absent: the runtime's stdio transport takes command, args and env and
	 * has no working-directory knob, so a pack carrying one reads as a control that was
	 * configured while doing nothing.
	 */
	private static final Set<String> MCP_SERVER_KEYS = Set.of("type", "command", "args", "env", "url", "headers",
			"enabled");

	/**
	 * The keys each transport in {@code mcp.json} takes beyond the shared {@code type}
	 * and {@code enabled} — a key declared on the wrong transport is configured while
	 * doing nothing, and refused like one.
	 */
	private static final Map<String, Set<String>> MCP_TRANSPORT_KEYS = Map.of("stdio", Set.of("command", "args", "env"),
			"http", Set.of("url", "headers"));

	/**
	 * The reference kinds the runtime can construct from pack files — a skills folder, a
	 * directory, a document, a short literal brief. Anything else is refused here rather
	 * than at run time, because a reference is built by code through the platform's own
	 * reference types and no recipe exists for a fourth kind.
	 */
	private static final Set<String> REFERENCE_KINDS = Set.of("skills", "directory", "document", "brief");

	/**
	 * Kinds that name a path that has to exist. A {@code brief} is literal text and needs
	 * no backing file, which is the whole point of that kind.
	 */
	private static final Set<String> PATH_BACKED_KINDS = Set.of("skills", "directory", "document");

	/**
	 * Kinds that end up listing tools to a step. A {@code skills} folder lists its
	 * activation tools and a {@code directory} its read tools; a {@code document}
	 * contributes its content and a {@code brief} its text, and neither hands out a tool
	 * for a facade to stand in place of. This is a different question from
	 * {@link #PATH_BACKED_KINDS}, which asks only whether a path is needed — a document
	 * needs one and lists nothing — so the two sets are not one set with a second name.
	 */
	private static final Set<String> TOOL_LISTING_KINDS = Set.of("skills", "directory");

	/**
	 * The keys an action-step file may carry: the components of {@link ActionStepSpec},
	 * which is the model the writer emits.
	 */
	private static final Set<String> DECLARED_ACTION_STEP_KEYS = Set.of("stepType", "name", "description",
			"inputTypeNames", "outputTypeName", "prompt", "pre", "post", "cost", "value", "canRerun", "nullable",
			"toolGroups", "references", "llm", "tools", "subagents");

	/**
	 * The keys upstream's own action-step model carries that the writer never emits:
	 * {@code export}. The runtime stages step YAML verbatim, so it reaches the upstream
	 * reader and is honored at deploy — but the writer serializes {@link ActionStepSpec},
	 * so a save drops it. That is a different sentence from "not implemented", which is
	 * why it is its own check.
	 */
	private static final Set<String> UPSTREAM_ACTION_STEP_KEYS;
	static {
		Set<String> keys = new HashSet<>(DECLARED_ACTION_STEP_KEYS);
		keys.add("export");
		UPSTREAM_ACTION_STEP_KEYS = Set.copyOf(keys);
	}

	/**
	 * The keys a form-step file may carry: the components of {@link FormStepSpec}. A form
	 * step is a smith kind the upstream reader does not know, so its declared set is also
	 * its upstream set — the writer emits every component and no other key is honored.
	 */
	private static final Set<String> DECLARED_FORM_STEP_KEYS = Set.of("stepType", "name", "description", "instruction",
			"outputTypeName");

	/** The keys a goal file may carry — the components of {@link GoalStepSpec}. */
	private static final Set<String> DECLARED_GOAL_KEYS = Set.of("stepType", "name", "description", "outputTypeName",
			"export", "remote", "exportName", "startingInputTypeNames");

	/**
	 * Upstream's {@code GoalSpec} carries the five fields below and nothing else. The
	 * format's export declarations — {@code remote}, {@code exportName} and
	 * {@code startingInputTypeNames} — are implemented by the runtime's smith goal step
	 * type rather than by upstream's reader, so a goal file's declared set is wider than
	 * its upstream set: the writer keeps the declarations, and only a goal carrying one
	 * of them stages under the smith step type.
	 */
	private static final Set<String> UPSTREAM_GOAL_KEYS = Set.of("stepType", "name", "description", "outputTypeName",
			"export");

	/**
	 * The five presentation flows the format accepts, equal to the set the surface
	 * renders — a flow the emitter does not render is refused here rather than failing at
	 * run time. A pack names one and never defines one; the set is centrally owned, so a
	 * flow is added once, to the emitter and here together, rather than per pack.
	 */
	public static final Set<String> PRESENTATION_FLOWS = Set.of("detail", "list", "compare", "form", "timeline");

	/**
	 * The widget kinds a {@code response} entry may name, equal to the set the surface
	 * will render — a widget the format does not own is refused here rather than at run
	 * time. The set is centrally owned, so a widget is added once, to the emitter and
	 * here together, rather than per pack.
	 */
	public static final Set<String> PRESENTATION_WIDGETS = Set.of("text", "code", "graph");

	/**
	 * The chart kinds a {@code graph} widget may carry, including {@code auto}, which
	 * asks the surface to infer the chart from the data. Centrally owned for the same
	 * reason as {@link #PRESENTATION_WIDGETS}: the format refuses what it does not
	 * render.
	 */
	public static final Set<String> PRESENTATION_CHART_KINDS = Set.of("auto", "bar", "line", "pie");

	/**
	 * The keys the pack's {@code a2ui.yml} may carry — the components of
	 * {@link Presentation}. The databind layer drops an unknown key in silence while the
	 * declaration still takes effect, so the file is read as written and anything beyond
	 * these three is refused.
	 */
	private static final Set<String> A2UI_FILE_KEYS = Set.of("flow", "bindings", "response");

	private final AgentSpecReader reader = new AgentSpecReader();

	private final Set<String> frameworkTypes;

	/**
	 * Null where no vocabulary was given, which keeps the dangling-name checks silent.
	 */
	private final Set<String> agentNames;

	public AgentSpecValidator() {
		this(defaultFrameworkTypes(), null);
	}

	public AgentSpecValidator(Set<String> frameworkTypes) {
		this(frameworkTypes, null);
	}

	/**
	 * A validator given the vocabulary of the deploy it checks against.
	 * @param frameworkTypes the built-in type names that need no declaration
	 * @param agentNames the agent names the deploy answers — subagent names resolve
	 * against them, and the tools names a step declares resolve against the tools they
	 * build; {@code null} keeps the dangling-name checks silent, since a per-pack
	 * validation cannot see which agents a source deploys
	 */
	public AgentSpecValidator(Set<String> frameworkTypes, Set<String> agentNames) {
		this.frameworkTypes = Set.copyOf(frameworkTypes);
		this.agentNames = (agentNames != null) ? Set.copyOf(agentNames) : null;
	}

	/**
	 * The built-in Embabel types that need not be declared in {@code types/}.
	 * @return the built-in framework type names
	 */
	public static Set<String> defaultFrameworkTypes() {
		return Set.of("UserInput", "com.embabel.agent.domain.io.UserInput", "SystemInput",
				"com.embabel.agent.domain.io.SystemInput", "BackgroundMessage",
				"com.embabel.agent.spec.model.BackgroundMessage", "AssistantMessage",
				"com.embabel.chat.AssistantMessage");
	}

	/**
	 * Validates a agent spec on disk: filesystem layout plus the semantic checks.
	 * @param dir the directory containing the agent spec
	 * @return the validation outcome
	 */
	public ValidationResult validate(Path dir) {
		List<ValidationIssue> issues = new ArrayList<>(checkLayout(dir));
		Map<String, Path> carriedSkills = new LinkedHashMap<>();
		issues.addAll(checkSkillFolders(dir, carriedSkills));
		Map<String, String> declaredReferences = new LinkedHashMap<>();
		issues.addAll(checkPackReferences(dir, carriedSkills, declaredReferences));
		issues.addAll(checkPackToolGroups(dir));
		issues.addAll(checkToolGroupsFilePreserved(dir));
		issues.addAll(checkPackMcpJson(dir));
		issues.addAll(checkMcpFilePreserved(dir));
		issues.addAll(checkStepFileKeys(dir));

		AgentSpec pack;
		try {
			pack = this.reader.read(dir);
		}
		catch (IOException | RuntimeException ex) {
			issues.add(ValidationIssue.of("PARSE_ERROR", "Failed to parse agent spec: " + ex.getMessage()));
			return new ValidationResult(issues);
		}
		issues.addAll(validate(pack).issues());
		issues.addAll(checkStepReferences(pack, carriedSkills, declaredReferences.keySet()));
		return new ValidationResult(issues);
	}

	// Only the pack's own and its immediate parent's skills/ are consulted — a higher
	// ancestor
	// would make a stray skills/ silently global; the pack's own copy wins a name tie.
	public Map<String, Path> carriedSkills(Path packDir) {
		Map<String, Path> carried = new LinkedHashMap<>();
		checkSkillFolders(packDir, carried);
		return carried;
	}

	/**
	 * Semantic checks on an in-memory pack (assumes the on-disk layout is already
	 * well-formed). A skill is a directory rather than a field, so the skill-folder and
	 * declared-reference checks are not part of this form — they run from
	 * {@link #validate(Path)}, which is the form that can see what the pack carries.
	 * @param pack the in-memory agent spec to check
	 * @return the validation outcome
	 */
	public ValidationResult validate(AgentSpec pack) {
		List<ValidationIssue> issues = new ArrayList<>();
		checkExportedGoal(pack, issues);

		Set<String> declaredTypes = declaredTypeNames(pack);
		for (ActionStepSpec step : pack.steps()) {
			checkTypeReferences(step, declaredTypes, issues);
			checkPromptReferences(step, pack, issues);
			checkDeclaredInputsReachPrompt(step, issues);
			checkSubagentDeclarations(step, declaredTypes, issues);
			checkDanglingCompositionNames(step, issues);
		}
		// Invariant-3 exemption: a form step is not prompt-backed, so the prompt checks
		// above do not run for it. It declares an instruction and an output type instead,
		// and the output type is the one check below resolves.
		for (FormStepSpec step : pack.formSteps()) {
			checkFormStepTypeReference(step, declaredTypes, issues);
		}
		if (pack.goal() != null) {
			checkGoalTypeReference(pack.goal(), declaredTypes, issues);
		}
		checkGoalPresentation(pack.presentation(), declaredTypes, issues);
		checkResponseDeclaration(pack, issues);
		return new ValidationResult(issues);
	}

	// --- layout ---------------------------------------------------------------

	private List<ValidationIssue> checkLayout(Path dir) {
		List<ValidationIssue> issues = new ArrayList<>();
		if (!Files.isRegularFile(dir.resolve("manifest.yml"))) {
			issues.add(ValidationIssue.of("LAYOUT_MISSING_MANIFEST", "manifest.yml is missing"));
		}
		if (!Files.isRegularFile(dir.resolve("goal.yml"))) {
			issues.add(ValidationIssue.of("LAYOUT_MISSING_GOAL", "goal.yml is missing (incomplete agent spec)"));
		}
		Path stepsDir = dir.resolve("steps");
		if (!Files.isDirectory(stepsDir)) {
			issues.add(ValidationIssue.of("LAYOUT_MISSING_STEPS", "steps/ directory is missing"));
		}
		else if (countYaml(stepsDir) == 0) {
			issues.add(ValidationIssue.of("LAYOUT_EMPTY_STEPS", "steps/ contains no action-step files"));
		}
		if (!Files.isDirectory(dir.resolve("types"))) {
			issues.add(ValidationIssue.of("LAYOUT_MISSING_TYPES", "types/ directory is missing"));
		}
		return issues;
	}

	private long countYaml(Path dir) {
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(Files::isRegularFile).filter((f) -> {
				String n = f.getFileName().toString();
				return n.endsWith(".yml") || n.endsWith(".yaml");
			}).count();
		}
		catch (IOException ex) {
			return 0;
		}
	}

	// --- skill folders --------------------------------------------------------

	/**
	 * Checks the optional {@code skills/} directories and collects the names they carry.
	 * A pack with no such directory is unchanged: the directory is optional, and nothing
	 * here fires for it.
	 * @param packDir the pack's directory
	 * @param carried filled with each skill name the pack can answer, mapped to the
	 * folder serving it (the pack's own copy shadowing a shared one)
	 * @return the issues found, one per folder that is not a skill
	 */
	private List<ValidationIssue> checkSkillFolders(Path packDir, Map<String, Path> carried) {
		List<ValidationIssue> issues = new ArrayList<>();
		Map<String, Path> own = new LinkedHashMap<>();
		issues.addAll(scanSkills(packDir.resolve(SKILLS_DIR), SKILLS_DIR, own));
		Map<String, Path> shared = new LinkedHashMap<>();
		Path parent = packDir.getParent();
		if (parent != null) {
			issues.addAll(scanSkills(parent.resolve(SKILLS_DIR), "../" + SKILLS_DIR, shared));
		}
		carried.putAll(own);
		shared.forEach(carried::putIfAbsent);
		return issues;
	}

	// A folder without SKILL.md is reported by name, not skipped — upstream would
	// silently drop it.
	private List<ValidationIssue> scanSkills(Path skillsDir, String locationPrefix, Map<String, Path> into) {
		List<ValidationIssue> issues = new ArrayList<>();
		if (!Files.isDirectory(skillsDir)) {
			return issues;
		}
		List<Path> folders;
		try (Stream<Path> entries = Files.list(skillsDir)) {
			folders = entries.filter(Files::isDirectory).sorted(Comparator.comparing(Path::toString)).toList();
		}
		catch (IOException ex) {
			return issues;
		}
		for (Path folder : folders) {
			String folderName = folder.getFileName().toString();
			Path definition = folder.resolve(SKILL_FILE);
			if (!Files.isRegularFile(definition)) {
				issues.add(
						ValidationIssue.of("SKILL_MISSING_DEFINITION",
								"skills folder '" + folderName + "' carries no " + SKILL_FILE
										+ ", so the pack does not carry it as a skill",
								locationPrefix + "/" + folderName));
				continue;
			}
			into.put(declaredSkillName(definition, folderName), folder);
		}
		return issues;
	}

	/**
	 * The name a skill declares in its front matter, which is what a step's
	 * {@code references} entry names. The folder name answers when the file carries no
	 * front matter or no {@code name} key, so a skill is never unresolvable because of a
	 * formatting detail of its own document.
	 * @param skillMd the {@code SKILL.md} file
	 * @param folderName the folder's name, used as the fallback
	 * @return the name the skill answers to
	 */
	private String declaredSkillName(Path skillMd, String folderName) {
		try {
			String frontMatter = frontMatter(Files.readString(skillMd));
			if (frontMatter == null) {
				return folderName;
			}
			Map<?, ?> meta = Yaml.mapper().readValue(frontMatter, Map.class);
			Object name = meta.get("name");
			return (name instanceof String declared && !declared.isBlank()) ? declared.trim() : folderName;
		}
		catch (IOException | RuntimeException ex) {
			return folderName;
		}
	}

	/**
	 * The YAML block delimited by a leading pair of {@code ---} lines, or {@code null}
	 * when the document does not open with one.
	 * @param content the document's text
	 * @return the front matter, or {@code null}
	 */
	private static String frontMatter(String content) {
		String[] lines = content.split("\\R");
		if (lines.length < 2 || !lines[0].strip().equals("---")) {
			return null;
		}
		StringBuilder body = new StringBuilder();
		for (int i = 1; i < lines.length; i++) {
			if (lines[i].strip().equals("---")) {
				return body.toString();
			}
			body.append(lines[i]).append('\n');
		}
		return null;
	}

	// --- pack-carried references (step declarations) ---------------------------

	/**
	 * Checks the reference declarations the pack's steps carry inline: kind, backing
	 * path, switches on kinds that hand them out, and a name unique once sanitized and
	 * declared one way across the pack.
	 * @param packDir the pack's directory
	 * @param carriedSkills the skills the pack carries, keyed by name
	 * @param declaredNames the references the pack declares, filled with each name
	 * @return the issues found
	 */
	private List<ValidationIssue> checkPackReferences(Path packDir, Map<String, Path> carriedSkills,
			Map<String, String> declaredNames) {
		List<ValidationIssue> issues = new ArrayList<>();
		List<Path> stepFiles;
		try (Stream<Path> files = Files.list(packDir.resolve("steps"))) {
			stepFiles = files.filter(Files::isRegularFile)
				.filter(this::isYamlFile)
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
		catch (IOException ex) {
			return issues;
		}
		Map<String, String> prefixOwners = new LinkedHashMap<>();
		carriedSkills.keySet().forEach((skill) -> prefixOwners.put(toolPrefix(skill), "skill '" + skill + "'"));
		Map<String, String> declarationSignatures = new LinkedHashMap<>();
		for (Path stepFile : stepFiles) {
			Map<String, Object> step;
			try {
				step = Yaml.mapper().readValue(Files.readString(stepFile), Map.class);
			}
			catch (IOException | RuntimeException ex) {
				// Unparseable, so the parse failure is the finding, not this one.
				continue;
			}
			if ((step == null) || !(step.get("references") instanceof List<?> entries)) {
				continue;
			}
			String location = "steps/" + stepFile.getFileName();
			for (Object entry : entries) {
				if (!(entry instanceof Map<?, ?> fields)) {
					// A bare name asks for a reference the pack carries; the resolution
					// check answers it once the pack is parsed.
					continue;
				}
				issues.addAll(checkReferenceDeclaration(asStringMap(fields), location, packDir, prefixOwners,
						declaredNames, declarationSignatures));
			}
		}
		return issues;
	}

	private List<ValidationIssue> checkReferenceDeclaration(Map<String, Object> entry, String location, Path packDir,
			Map<String, String> prefixOwners, Map<String, String> declaredNames, Map<String, String> signatures) {
		List<ValidationIssue> issues = new ArrayList<>();
		String name = stringValue(entry.get("name"));
		if (name == null || name.isBlank()) {
			issues.add(ValidationIssue.of("REFERENCE_UNNAMED",
					"a reference declaration carries no name, so no step can ask for it", location));
			return issues;
		}
		String kind = stringValue(entry.get("kind"));
		if (kind == null) {
			// An object without a kind is the bare-name form in another shape: the model
			// normalizes it to a name, and the resolution check answers it.
			return issues;
		}
		if (!REFERENCE_KINDS.contains(kind)) {
			issues.add(ValidationIssue.of("REFERENCE_UNKNOWN_KIND",
					"reference '" + name + "' declares kind '" + kind
							+ "', which the runtime cannot construct. The kinds it can are " + REFERENCE_KINDS,
					location));
		}
		if (PATH_BACKED_KINDS.contains(kind)) {
			String path = stringValue(entry.get("path"));
			if (path == null || path.isBlank()) {
				issues.add(ValidationIssue.of("REFERENCE_MISSING_PATH",
						"reference '" + name + "' of kind '" + kind + "' declares no path to be constructed from",
						location));
			}
			else if (!backingPathExists(packDir, path, kind)) {
				issues.add(ValidationIssue.of("REFERENCE_MISSING_PATH", "reference '" + name + "' of kind '" + kind
						+ "' points at '" + path + "', which the pack does not carry", location));
			}
		}
		if (Boolean.TRUE.equals(entry.get("scripts")) && !"skills".equals(kind)) {
			issues.add(
					ValidationIssue.of(
							"REFERENCE_SCRIPTS_UNSUPPORTED", "reference '" + name + "' asks for scripts, which kind '"
									+ kind + "' does not offer; only a skills folder hands out script tools",
							location));
		}
		if (Boolean.TRUE.equals(entry.get("unfolding")) && !TOOL_LISTING_KINDS.contains(kind)) {
			issues.add(ValidationIssue.of("REFERENCE_UNFOLDING_UNSUPPORTED", "reference '" + name
					+ "' asks for unfolding, which kind '" + kind
					+ "' does not offer; a facade lists one tool in place of the tools a reference would list, and "
					+ "this kind lists none", location));
		}

		String prefix = toolPrefix(name);
		if (prefix.isBlank() || prefix.chars().allMatch((c) -> c == '_')) {
			issues.add(ValidationIssue.of("REFERENCE_UNUSABLE_NAME",
					"reference name '" + name + "' sanitizes to '" + prefix + "', which cannot become a tool prefix",
					location));
		}
		String owner = prefixOwners.get(prefix);
		// The same name declared by two steps is one reference, not a collision: the
		// signature check below is what separates that case from two declarations that
		// differ.
		if ((owner != null) && !owner.equals("reference '" + name + "'")) {
			issues.add(
					ValidationIssue
						.of("REFERENCE_PREFIX_COLLISION",
								"reference '" + name + "' and " + owner + " both sanitize to the tool prefix '" + prefix
										+ "', so one reference's tools would silently overwrite the other's",
								location));
		}
		prefixOwners.put(prefix, "reference '" + name + "'");

		String signature = kind + "|" + entry.get("path") + "|" + entry.get("scripts") + "|" + entry.get("unfolding");
		String previous = signatures.put(name, signature);
		if ((previous != null) && !previous.equals(signature)) {
			issues.add(ValidationIssue.of("REFERENCE_CONFLICT",
					"reference '" + name + "' is declared differently by two steps of the pack, so the runtime would "
							+ "construct one reference and let the other overwrite it in silence",
					location));
		}
		declaredNames.put(name, kind);
		return issues;
	}

	/**
	 * Whether the path a path-backed reference names exists in the shape that kind needs:
	 * a directory for a skills folder or a directory, a file for a document.
	 * @param packDir the pack's directory, which the path is resolved against
	 * @param path the declared path
	 * @param kind the declared kind
	 * @return true when the backing path is there in the right shape
	 */
	private boolean backingPathExists(Path packDir, String path, String kind) {
		Path target = packDir.resolve(path).normalize();
		if ("document".equals(kind)) {
			return Files.isRegularFile(target);
		}
		return Files.isDirectory(target);
	}

	private static String stringValue(Object value) {
		return (value instanceof String text) ? text : null;
	}

	private static Map<String, Object> asStringMap(Map<?, ?> entry) {
		Map<String, Object> out = new LinkedHashMap<>();
		entry.forEach((k, v) -> out.put(String.valueOf(k), v));
		return out;
	}

	/**
	 * The tool prefix the platform derives from a reference name: every non-alphanumeric
	 * character becomes an underscore and the result is lowercased, so {@code repo-notes}
	 * and {@code repo.notes} are one prefix to the platform — which is how one
	 * reference's tools silently overwrite another's.
	 * @param referenceName the name as declared
	 * @return the prefix that name becomes on the wire
	 */
	static String toolPrefix(String referenceName) {
		return referenceName.replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
	}

	// --- pack tool groups (tool-groups.yml) -----------------------------------

	/**
	 * Checks the optional {@code tool-groups.yml}: the file's keys are the ones the
	 * format implements, every declared group carries a role and at least one tool, and
	 * every value has the shape the runtime registers groups from. A group the file
	 * cannot name, or that names no tool, is a declaration that would answer its role
	 * with nothing — refused here rather than resolved to silence at run time.
	 * @param packDir the pack's directory
	 * @return the issues found
	 */
	private List<ValidationIssue> checkPackToolGroups(Path packDir) {
		Path file = packDir.resolve(PackToolGroups.FILE);
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		Map<?, ?> root;
		try {
			root = Yaml.mapper().readValue(Files.readString(file), Map.class);
		}
		catch (IOException | RuntimeException ex) {
			return List.of(ValidationIssue.of("PARSE_ERROR",
					PackToolGroups.FILE + " could not be read as a tool-group declaration: " + ex.getMessage(),
					PackToolGroups.FILE));
		}
		if (root == null) {
			return List.of();
		}
		List<ValidationIssue> issues = new ArrayList<>();
		for (Object key : root.keySet()) {
			if (!TOOL_GROUP_FILE_KEYS.contains(String.valueOf(key))) {
				issues.add(ValidationIssue.of("TOOL_GROUPS_UNKNOWN_KEY",
						PackToolGroups.FILE + " carries key '" + key
								+ "', which the format does not implement. The keys it has are " + TOOL_GROUP_FILE_KEYS,
						PackToolGroups.FILE));
			}
		}
		Object includes = root.get("includes");
		if (includes != null) {
			if (includes instanceof Map<?, ?> groups) {
				for (Map.Entry<?, ?> entry : groups.entrySet()) {
					checkToolGroupDeclaration(entry, issues);
				}
			}
			else {
				issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED",
						"includes must be a mapping of role to group declaration, and is not", PackToolGroups.FILE));
			}
		}
		Object excludes = root.get("excludes");
		if (excludes != null && !(excludes instanceof List<?>)) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED", "excludes must be a list of tool names, and is not",
					PackToolGroups.FILE));
		}
		else if (excludes instanceof List<?> excludedTools
				&& excludedTools.stream().anyMatch((tool) -> !(tool instanceof String))) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED", "excludes must be a list of tool names, and is not",
					PackToolGroups.FILE));
		}
		Object version = root.get("version");
		if (version != null && !(version instanceof String)) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED", "version must be a string, and is not",
					PackToolGroups.FILE));
		}
		Object lazyInit = root.get("lazyInit");
		if (lazyInit != null && !(lazyInit instanceof Boolean)) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED", "lazyInit must be a boolean, and is not",
					PackToolGroups.FILE));
		}
		return issues;
	}

	private void checkToolGroupDeclaration(Map.Entry<?, ?> entry, List<ValidationIssue> issues) {
		String role = (entry.getKey() instanceof String declared) ? declared.trim() : null;
		if (role == null || role.isBlank()) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_GROUP_UNNAMED",
					"a group in " + PackToolGroups.FILE + " carries no role, so no step can name it",
					PackToolGroups.FILE));
			return;
		}
		if (!(entry.getValue() instanceof Map<?, ?> declaration)) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED",
					"group '" + role + "' is not a declaration mapping of description, provider and tools",
					PackToolGroups.FILE));
			return;
		}
		for (Object key : declaration.keySet()) {
			if (!TOOL_GROUP_DECLARATION_KEYS.contains(String.valueOf(key))) {
				issues.add(ValidationIssue.of("TOOL_GROUPS_UNKNOWN_KEY",
						"group '" + role + "' carries key '" + key
								+ "', which the format does not implement. The keys a declaration " + "has are "
								+ TOOL_GROUP_DECLARATION_KEYS,
						PackToolGroups.FILE));
			}
		}
		Object tools = declaration.get("tools");
		if (tools == null) {
			issues.add(noTools(role));
		}
		else if (!(tools instanceof List<?> listed)) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED",
					"group '" + role + "' declares tools that are not a list of names", PackToolGroups.FILE));
		}
		else if (listed.isEmpty()) {
			issues.add(noTools(role));
		}
		else if (listed.stream().anyMatch((tool) -> !(tool instanceof String))) {
			issues.add(ValidationIssue.of("TOOL_GROUPS_MALFORMED",
					"group '" + role + "' declares tools that are not all names", PackToolGroups.FILE));
		}
	}

	private static ValidationIssue noTools(String role) {
		return ValidationIssue.of("TOOL_GROUPS_NO_TOOLS",
				"group '" + role + "' declares no tools, so it would answer its role with nothing for a step to call",
				PackToolGroups.FILE);
	}

	private List<ValidationIssue> checkToolGroupsFilePreserved(Path packDir) {
		if (!Files.isRegularFile(packDir.resolve(PackToolGroups.FILE))) {
			return List.of();
		}
		return List.of(ValidationIssue.advisory("TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE",
				PackToolGroups.FILE + " has no representation in the model the writer emits, so a rewrite of this pack"
						+ " (a studio save, a builder repair) drops it and the tool groups it declares with it",
				PackToolGroups.FILE));
	}

	// --- pack MCP servers (mcp.json) -------------------------------------------

	/**
	 * Checks the optional {@code mcp.json}: the file's keys are the ones the format
	 * implements, every declared server names itself, carries a transport the format
	 * connects and that transport's required field, and every value has the shape the
	 * runtime builds transports from. A server the file cannot name, or that names no
	 * transport or no required field, is a declaration the runtime cannot connect —
	 * refused here rather than skipped in silence at boot.
	 * @param packDir the pack's directory
	 * @return the issues found
	 */
	private List<ValidationIssue> checkPackMcpJson(Path packDir) {
		Path file = packDir.resolve(PackMcpServers.FILE);
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		Map<?, ?> root;
		try {
			root = Json.mapper().readValue(Files.readString(file), Map.class);
		}
		catch (IOException | RuntimeException ex) {
			return List.of(ValidationIssue.of("PARSE_ERROR",
					PackMcpServers.FILE + " could not be read as an MCP server declaration: " + ex.getMessage(),
					PackMcpServers.FILE));
		}
		if (root == null) {
			return List.of();
		}
		List<ValidationIssue> issues = new ArrayList<>();
		for (Object key : root.keySet()) {
			if (!MCP_FILE_KEYS.contains(String.valueOf(key))) {
				issues.add(ValidationIssue.of("MCP_SERVERS_UNKNOWN_KEY",
						PackMcpServers.FILE + " carries key '" + key
								+ "', which the format does not implement. The keys it has are " + MCP_FILE_KEYS,
						PackMcpServers.FILE));
			}
		}
		Object servers = root.get("mcpServers");
		if (servers != null) {
			if (servers instanceof Map<?, ?> declared) {
				for (Map.Entry<?, ?> entry : declared.entrySet()) {
					checkMcpServerDeclaration(entry, issues);
				}
			}
			else {
				issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED",
						"mcpServers must be a mapping of server name to declaration, and is not", PackMcpServers.FILE));
			}
		}
		return issues;
	}

	private void checkMcpServerDeclaration(Map.Entry<?, ?> entry, List<ValidationIssue> issues) {
		String name = (entry.getKey() instanceof String declared) ? declared.trim() : null;
		if (name == null || name.isBlank()) {
			issues.add(ValidationIssue.of("MCP_SERVERS_SERVER_UNNAMED",
					"a server in " + PackMcpServers.FILE + " carries no name, so no client can name it",
					PackMcpServers.FILE));
			return;
		}
		if (!(entry.getValue() instanceof Map<?, ?> declaration)) {
			issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED", "server '" + name
					+ "' is not a declaration mapping of type, command, args, env, url, headers" + " and enabled",
					PackMcpServers.FILE));
			return;
		}
		for (Object key : declaration.keySet()) {
			if (!MCP_SERVER_KEYS.contains(String.valueOf(key))) {
				issues.add(ValidationIssue.of("MCP_SERVERS_UNKNOWN_KEY",
						"server '" + name + "' carries key '" + key
								+ "', which the format does not implement. The keys a declaration " + "has are "
								+ MCP_SERVER_KEYS,
						PackMcpServers.FILE));
			}
		}
		Object type = declaration.get("type");
		if (!(type instanceof String transport) || !MCP_TRANSPORT_KEYS.containsKey(transport)) {
			issues.add(ValidationIssue.of("MCP_SERVERS_UNKNOWN_TYPE", "server '" + name + "' carries type '" + type
					+ "', which is not one of the transports the format connects: " + MCP_TRANSPORT_KEYS.keySet(),
					PackMcpServers.FILE));
			return;
		}
		boolean stdio = "stdio".equals(transport);
		String requiredKey = stdio ? "command" : "url";
		Object required = declaration.get(requiredKey);
		if (required == null) {
			issues.add(ValidationIssue.of(
					stdio ? "MCP_SERVERS_NO_COMMAND" : "MCP_SERVERS_NO_URL", "server '" + name + "' declares no "
							+ requiredKey + ", so the runtime has nothing to " + (stdio ? "run" : "connect to"),
					PackMcpServers.FILE));
		}
		else if (!(required instanceof String)) {
			issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED", requiredKey + " must be a string, and is not",
					PackMcpServers.FILE));
		}
		Set<String> taken = MCP_TRANSPORT_KEYS.get(transport);
		for (Object key : declaration.keySet()) {
			String declared = String.valueOf(key);
			if (!"type".equals(declared) && !"enabled".equals(declared) && !taken.contains(declared)) {
				issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED", "server '" + name + "' declares key '" + declared
						+ "', which a " + transport + " server does not take", PackMcpServers.FILE));
			}
		}
		checkMcpStringList(name, "args", declaration.get("args"), issues);
		checkMcpStringMap(name, "env", declaration.get("env"), issues);
		checkMcpStringMap(name, "headers", declaration.get("headers"), issues);
		Object enabled = declaration.get("enabled");
		if (enabled != null && !(enabled instanceof Boolean)) {
			issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED", "enabled must be a boolean, and is not",
					PackMcpServers.FILE));
		}
	}

	private static void checkMcpStringList(String name, String key, Object value, List<ValidationIssue> issues) {
		if (value == null) {
			return;
		}
		if (!(value instanceof List<?> listed) || listed.stream().anyMatch((item) -> !(item instanceof String))) {
			issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED",
					"server '" + name + "' declares " + key + " that is not a list of names", PackMcpServers.FILE));
		}
	}

	private static void checkMcpStringMap(String name, String key, Object value, List<ValidationIssue> issues) {
		if (value == null) {
			return;
		}
		if (!(value instanceof Map<?, ?> mapped) || !isStringMap(mapped)) {
			issues.add(ValidationIssue.of("MCP_SERVERS_MALFORMED",
					"server '" + name + "' declares " + key + " that is not a mapping of names to values",
					PackMcpServers.FILE));
		}
	}

	private static boolean isStringMap(Map<?, ?> map) {
		return map.entrySet().stream().allMatch((e) -> e.getKey() instanceof String && e.getValue() instanceof String);
	}

	private List<ValidationIssue> checkMcpFilePreserved(Path packDir) {
		if (!Files.isRegularFile(packDir.resolve(PackMcpServers.FILE))) {
			return List.of();
		}
		return List.of(ValidationIssue.advisory("MCP_FILE_NOT_PRESERVED_ON_REWRITE",
				PackMcpServers.FILE + " has no representation in the model the writer emits, so a rewrite of this pack"
						+ " (a studio save, a builder repair) drops it and the MCP servers it declares with it",
				PackMcpServers.FILE));
	}

	// --- step file keys -------------------------------------------------------

	private List<ValidationIssue> checkStepFileKeys(Path dir) {
		List<ValidationIssue> issues = new ArrayList<>();
		issues.addAll(checkFileKeys(dir.resolve("goal.yml"), DECLARED_GOAL_KEYS, UPSTREAM_GOAL_KEYS, "goal.yml", true));
		issues.addAll(checkA2uiFileKeys(dir));
		Path stepsDir = dir.resolve("steps");
		if (!Files.isDirectory(stepsDir)) {
			return issues;
		}
		List<Path> stepFiles;
		try (Stream<Path> files = Files.list(stepsDir)) {
			stepFiles = files.filter(Files::isRegularFile)
				.filter(this::isYamlFile)
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
		catch (IOException ex) {
			return issues;
		}
		for (Path stepFile : stepFiles) {
			String location = "steps/" + stepFile.getFileName();
			if (isFormStepFile(stepFile)) {
				issues
					.addAll(checkFileKeys(stepFile, DECLARED_FORM_STEP_KEYS, DECLARED_FORM_STEP_KEYS, location, false));
			}
			else {
				issues.addAll(
						checkFileKeys(stepFile, DECLARED_ACTION_STEP_KEYS, UPSTREAM_ACTION_STEP_KEYS, location, false));
			}
		}
		return issues;
	}

	private boolean isFormStepFile(Path stepFile) {
		try {
			Map<String, Object> written = Yaml.mapper().readValue(Files.readString(stepFile), Map.class);
			return (written != null) && FormStepSpec.STEP_TYPE.equals(written.get("stepType"));
		}
		catch (IOException | RuntimeException ex) {
			// Unparseable, so the key check below reports the parse failure, not this.
			return false;
		}
	}

	/**
	 * Compares the keys of one step file against what the format implements.
	 * @param file the file as written
	 * @param declaredKeys the keys the writer emits for this kind of step
	 * @param upstreamKeys the keys the upstream reader accepts for this kind of step
	 * @param location the location the issues carry
	 * @param goalFile whether this is the goal file, whose extra keys are inert rather
	 * than honored
	 * @return the issues found
	 */
	private List<ValidationIssue> checkFileKeys(Path file, Set<String> declaredKeys, Set<String> upstreamKeys,
			String location, boolean goalFile) {
		List<ValidationIssue> issues = new ArrayList<>();
		if (!Files.isRegularFile(file)) {
			return issues;
		}
		Map<String, Object> written;
		try {
			written = Yaml.mapper().readValue(Files.readString(file), Map.class);
		}
		catch (IOException | RuntimeException ex) {
			// Unparseable, so keyless: the parse failure is the finding, not this one.
			return issues;
		}
		if (written == null) {
			return issues;
		}
		for (String key : new TreeSet<>(written.keySet())) {
			if (declaredKeys.contains(key)) {
				continue;
			}
			if (goalFile && DECLARED_ACTION_STEP_KEYS.contains(key)) {
				// A goal contributes no model call of its own, so an action key written
				// here is read by nothing. Upstream's GoalSpec has no references field at
				// all, which makes a references declaration on a goal inert rather than
				// invalid:
				// the pack still deploys, and the point of saying it is that the author
				// does not have to discover the silence at run time.
				issues.add(ValidationIssue.advisory(
						("references".equals(key)) ? "REFERENCES_INERT_ON_GOAL" : "KEY_INERT_ON_GOAL",
						"goal.yml declares '" + key
								+ "', which only an action step honors; a goal contributes no model call of its"
								+ " own, so the declaration is ignored",
						location));
				continue;
			}
			if (upstreamKeys.contains(key)) {
				issues.add(ValidationIssue.advisory("KEY_NOT_PRESERVED_ON_REWRITE", "'" + key
						+ "' is honored by the upstream reader through the runtime's verbatim staging but is not part of"
						+ " the model the writer emits, so it will not survive a rewrite of this pack", location));
				continue;
			}
			issues.add(ValidationIssue.of("UNKNOWN_STEP_KEY", "'" + key
					+ "' is not a key the agent spec format implements; the reader ignores it, so it reads as configured"
					+ " while doing nothing", location));
		}
		return issues;
	}

	/**
	 * Refuses a key written in the pack's {@code a2ui.yml} that the format does not
	 * implement: the databind layer drops an unknown key in silence while the declaration
	 * still takes effect, so the file is read as written and its top-level keys are
	 * compared against {@link #A2UI_FILE_KEYS}. {@code bindings} values are free-form
	 * names this check never opens; {@code response} values are checked by
	 * {@link #checkResponseDeclaration(AgentSpec, List)}.
	 * @param dir the pack's directory
	 * @return one refusal per offending key
	 */
	private List<ValidationIssue> checkA2uiFileKeys(Path dir) {
		Path file = dir.resolve("a2ui.yml");
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		Map<String, Object> written;
		try {
			written = Yaml.mapper().readValue(Files.readString(file), Map.class);
		}
		catch (IOException | RuntimeException ex) {
			// Unparseable, so keyless: the parse failure is the finding, not this one.
			return List.of();
		}
		if (written == null) {
			return List.of();
		}
		List<ValidationIssue> issues = new ArrayList<>();
		for (String key : new TreeSet<>(written.keySet())) {
			if (!A2UI_FILE_KEYS.contains(key)) {
				issues.add(ValidationIssue.of("PRESENTATION_UNKNOWN_KEY",
						"a2ui.yml carries '" + key + "', which the format does not implement; the declaration may"
								+ " carry 'flow', 'bindings' and 'response' only",
						"a2ui.yml"));
			}
		}
		return issues;
	}

	private boolean isYamlFile(Path file) {
		String name = file.getFileName().toString();
		return name.endsWith(".yml") || name.endsWith(".yaml");
	}

	// --- declared references --------------------------------------------------

	private List<ValidationIssue> checkStepReferences(AgentSpec pack, Map<String, Path> carriedSkills,
			Set<String> declaredReferences) {
		List<ValidationIssue> issues = new ArrayList<>();
		String carried = carriedSkills.keySet().stream().map((n) -> "'" + n + "'").collect(Collectors.joining(", "));
		String declared = declaredReferences.stream().map((n) -> "'" + n + "'").collect(Collectors.joining(", "));
		String whatItCarries = carried + ((carried.isEmpty() || declared.isEmpty()) ? "" : ", ") + declared;
		for (ActionStepSpec step : pack.steps()) {
			for (ReferenceSpec reference : step.references()) {
				if (reference.isDeclaration()) {
					// A declaration constructs its own reference; its name is already
					// among the declared references.
					continue;
				}
				String name = reference.name();
				if (carriedSkills.containsKey(name) || declaredReferences.contains(name)) {
					continue;
				}
				issues.add(ValidationIssue.of("DANGLING_REFERENCE",
						"action '" + step.name() + "' declares reference '" + name + "' which is "
								+ (whatItCarries.isEmpty() ? "not something the pack carries (it carries none)"
										: "not one of the references it carries (" + whatItCarries + ")"),
						"steps/" + step.name() + ".yml"));
			}
		}
		return issues;
	}

	// --- subagent composition --------------------------------------------------

	/**
	 * Checks each subagent a step declares: it names an agent, and its optional consuming
	 * type resolves like any other type reference.
	 * @param step the step to inspect
	 * @param declared the type names the pack declares in {@code types/}
	 * @param issues the issues to add to
	 */
	private void checkSubagentDeclarations(ActionStepSpec step, Set<String> declared, List<ValidationIssue> issues) {
		List<SubagentSpec> subagents = step.subagents();
		if (subagents == null) {
			return;
		}
		String location = "steps/" + step.name() + ".yml";
		for (SubagentSpec subagent : subagents) {
			String name = subagent.name();
			if ((name == null) || name.isBlank()) {
				issues.add(ValidationIssue.of("SUBAGENT_UNNAMED",
						"action '" + step.name() + "' declares a subagent with no name, so no agent can answer it",
						location));
				continue;
			}
			String consuming = subagent.consuming();
			if ((consuming != null) && !resolves(consuming, declared)) {
				issues.add(ValidationIssue.of("DANGLING_TYPE_REF", "subagent '" + name + "' consumes type '" + consuming
						+ "' which is neither framework-provided nor declared in types/", location));
			}
		}
	}

	/**
	 * Refuses the names nothing answers: a subagent name no deployed agent carries, and a
	 * tools name the deploy offers no tool under. Upstream drops an unresolved tools name
	 * in silence at emission, so the check exists the way the dangling-reference check
	 * does — and it fires only where the vocabulary exists, which is where the caller has
	 * said which agents the deploy answers.
	 * @param step the step to inspect
	 * @param issues the issues to add to
	 */
	private void checkDanglingCompositionNames(ActionStepSpec step, List<ValidationIssue> issues) {
		if (this.agentNames == null) {
			return;
		}
		String location = "steps/" + step.name() + ".yml";
		List<SubagentSpec> subagents = step.subagents();
		if (subagents != null) {
			for (SubagentSpec subagent : subagents) {
				String name = subagent.name();
				if ((name != null) && !name.isBlank() && !this.agentNames.contains(name)) {
					issues.add(ValidationIssue.of("DANGLING_SUBAGENT",
							"action '" + step.name() + "' names subagent '" + name
									+ "', which no agent the deploy answers; the agent names it knows are "
									+ knownNames(),
							location));
				}
			}
		}
		if (step.tools() != null) {
			for (String tool : step.tools()) {
				if (!this.agentNames.contains(tool)) {
					issues.add(ValidationIssue.of("DANGLING_TOOL", "action '" + step.name() + "' names tool '" + tool
							+ "', which the deploy offers no tool under; the names it offers are " + knownNames(),
							location));
				}
			}
		}
	}

	private String knownNames() {
		return this.agentNames.isEmpty() ? "none" : this.agentNames.toString();
	}

	// --- exported goal --------------------------------------------------------

	private void checkExportedGoal(AgentSpec pack, List<ValidationIssue> issues) {
		GoalStepSpec goal = pack.goal();
		if (goal == null) {
			issues.add(ValidationIssue.of("GOAL_MISSING", "No goal defined; a agent spec must expose a goal"));
			return;
		}
		if (!goal.isExported()) {
			issues.add(ValidationIssue.of("GOAL_NOT_EXPORTED",
					"goal.yml does not declare 'export: true'; no callable goal is exposed", "goal.yml"));
		}
	}

	// --- type references ------------------------------------------------------

	private void checkTypeReferences(ActionStepSpec step, Set<String> declared, List<ValidationIssue> issues) {
		String location = "steps/" + step.name() + ".yml";
		for (String input : step.inputTypeNames()) {
			if (!resolves(input, declared)) {
				issues.add(ValidationIssue.of("DANGLING_TYPE_REF",
						"input type '" + input + "' is neither framework-provided nor declared in types/", location));
			}
		}
		if (step.outputTypeName() != null && !resolves(step.outputTypeName(), declared)) {
			issues.add(ValidationIssue.of("DANGLING_TYPE_REF",
					"output type '" + step.outputTypeName() + "' is neither framework-provided nor declared in types/",
					location));
		}
	}

	private void checkGoalTypeReference(GoalStepSpec goal, Set<String> declared, List<ValidationIssue> issues) {
		if (goal.outputTypeName() != null && !resolves(goal.outputTypeName(), declared)) {
			issues.add(ValidationIssue.of("DANGLING_TYPE_REF", "goal output type '" + goal.outputTypeName()
					+ "' is neither framework-provided nor declared in types/", "goal.yml"));
		}
		if (goal.startingInputTypeNames() != null) {
			for (String input : goal.startingInputTypeNames()) {
				if (!resolves(input, declared)) {
					issues.add(ValidationIssue.of("DANGLING_TYPE_REF", "goal starting input type '" + input
							+ "' is neither framework-provided nor declared in types/", "goal.yml"));
				}
			}
		}
	}

	/**
	 * Checks a form step's output type resolves like any other type reference. The
	 * prompt-backed invariant (invariant 3) does not apply: a form step is not
	 * prompt-backed, so no prompt check runs for it. It declares an instruction and the
	 * output type whose properties become the form's controls.
	 * @param step the form step to inspect
	 * @param declared the type names the pack declares in {@code types/}
	 * @param issues the issues to add to
	 */
	private void checkFormStepTypeReference(FormStepSpec step, Set<String> declared, List<ValidationIssue> issues) {
		String location = "steps/" + step.name() + ".yml";
		String output = step.outputTypeName();
		if ((output == null) || output.isBlank()) {
			issues.add(ValidationIssue.of(
					"FORM_OUTPUT_TYPE_MISSING", "form step '" + step.name()
							+ "' declares no output type; a form renders the controls of the" + " type it declares",
					location));
			return;
		}
		if (!resolves(output, declared)) {
			issues.add(ValidationIssue.of("DANGLING_TYPE_REF", "form step '" + step.name() + "' output type '" + output
					+ "' is neither framework-provided nor declared in types/", location));
		}
	}

	/**
	 * Checks the pack's presentation declaration: the flow must be one the system owns,
	 * and every binding must resolve to a type the pack declares or the framework
	 * provides, following the same rule a prompt variable follows. A pack that declares
	 * no presentation is valid and renders through the default, so nothing fires for it.
	 * @param presentation the pack's {@code a2ui.yml} declaration, or {@code null}
	 * @param declared the type names the pack declares in {@code types/}
	 * @param issues the issues to add to
	 */
	private void checkGoalPresentation(Presentation presentation, Set<String> declared, List<ValidationIssue> issues) {
		if (presentation == null) {
			return;
		}
		if (presentation.flow() == null) {
			issues.add(ValidationIssue.of("PRESENTATION_UNKNOWN_FLOW",
					"the pack's a2ui.yml declares no flow; the flows the system owns are " + PRESENTATION_FLOWS,
					"a2ui.yml"));
		}
		else if (!PRESENTATION_FLOWS.contains(presentation.flow())) {
			issues.add(ValidationIssue.of("PRESENTATION_UNKNOWN_FLOW",
					"a2ui.yml declares presentation flow '" + presentation.flow()
							+ "', which the system does not implement; the flows it owns are " + PRESENTATION_FLOWS,
					"a2ui.yml"));
		}
		for (Map.Entry<String, String> binding : presentation.bindings().entrySet()) {
			if (!resolves(binding.getValue(), declared)) {
				issues.add(ValidationIssue.of(
						"PRESENTATION_DANGLING_BINDING", "presentation binding '" + binding.getKey() + "' names type '"
								+ binding.getValue() + "', which is neither framework-provided nor declared in types/",
						"a2ui.yml"));
			}
		}
	}

	/**
	 * Checks the pack's {@code response} mapping: every entry names a widget the system
	 * owns, a chart kind rides only a graph widget, and every key is a property of the
	 * goal's declared output type — the check that only fires when the goal names an
	 * {@code outputTypeName} resolving to a type declared in {@code types/}, since a
	 * framework type has no own-property list to resolve against.
	 * @param pack the in-memory agent spec to check
	 * @param issues the issues to add to
	 */
	private void checkResponseDeclaration(AgentSpec pack, List<ValidationIssue> issues) {
		Presentation presentation = pack.presentation();
		if (presentation == null || presentation.response() == null) {
			return;
		}
		String outputTypeName = pack.goalOutputType();
		DynamicTypeDef outputType = null;
		if (outputTypeName != null) {
			outputType = pack.type(outputTypeName);
			if (outputType == null) {
				outputType = pack.type(shortName(outputTypeName));
			}
		}
		for (Map.Entry<String, ResponseWidget> entry : presentation.response().entrySet()) {
			ResponseWidget widget = entry.getValue();
			String widgetName = (widget != null) ? widget.widget() : null;
			if (widgetName == null || !PRESENTATION_WIDGETS.contains(widgetName)) {
				issues.add(ValidationIssue.of("PRESENTATION_UNKNOWN_WIDGET",
						"a2ui.yml response field '" + entry.getKey() + "' names widget '" + widgetName
								+ "', which the system does not implement; the widgets it owns are "
								+ PRESENTATION_WIDGETS,
						"a2ui.yml"));
			}
			if (widget != null && widget.kind() != null
					&& (!"graph".equals(widgetName) || !PRESENTATION_CHART_KINDS.contains(widget.kind()))) {
				issues.add(ValidationIssue.of("PRESENTATION_UNKNOWN_CHART_KIND",
						"a2ui.yml response field '" + entry.getKey() + "' declares chart kind '" + widget.kind()
								+ "' on widget '" + widgetName + "', which the system does not implement; a chart"
								+ " kind rides a graph widget only, and the chart kinds it owns are "
								+ PRESENTATION_CHART_KINDS,
						"a2ui.yml"));
			}
			if (outputType != null && !outputType.hasProperty(entry.getKey())) {
				issues.add(ValidationIssue.of(
						"PRESENTATION_DANGLING_RESPONSE_FIELD", "a2ui.yml response field '" + entry.getKey()
								+ "' is not a property of the goal's output type '" + outputType.name() + "'",
						"a2ui.yml"));
			}
		}
	}

	private boolean resolves(String typeName, Set<String> declared) {
		if (typeName == null) {
			return false;
		}
		return this.frameworkTypes.contains(typeName) || declared.contains(typeName)
				|| declared.contains(shortName(typeName));
	}

	private Set<String> declaredTypeNames(AgentSpec pack) {
		Set<String> names = new HashSet<>();
		for (DynamicTypeDef type : pack.types()) {
			names.add(type.name());
		}
		return names;
	}

	// --- prompt references ----------------------------------------------------

	private void checkPromptReferences(ActionStepSpec step, AgentSpec pack, List<ValidationIssue> issues) {
		if (step.prompt() == null || step.prompt().isBlank()) {
			issues.add(ValidationIssue.of("PROMPT_MISSING", "action has no prompt", "steps/" + step.name() + ".yml"));
			return;
		}

		// Map the decapitalized input-type short name to the declared type (if any).
		Map<String, String> varToType = new LinkedHashMap<>();
		for (String input : step.inputTypeNames()) {
			varToType.put(decapitalize(shortName(input)), input);
		}

		Matcher matcher = PROMPT_REF.matcher(step.prompt());
		Set<String> seen = new HashSet<>();
		while (matcher.find()) {
			String var = matcher.group(1);
			String prop = matcher.group(2);
			if (seen.contains(var + ((prop != null) ? "." + prop : ""))) {
				continue;
			}
			seen.add(var + ((prop != null) ? "." + prop : ""));

			if (!varToType.containsKey(var)) {
				issues.add(ValidationIssue.of("PROMPT_UNDECLARED_INPUT",
						"prompt references '{{" + var + ((prop != null) ? "." + prop : "")
								+ "}}' which is not bound by any declared input type",
						"steps/" + step.name() + ".yml"));
				continue;
			}
			if (prop != null) {
				DynamicTypeDef type = pack.type(shortName(varToType.get(var)));
				if (type != null && !type.hasProperty(prop)) {
					issues.add(ValidationIssue.of(
							"PROMPT_UNKNOWN_PROPERTY", "prompt references property '" + prop
									+ "' which is not declared on type '" + type.name() + "'",
							"steps/" + step.name() + ".yml"));
				}
			}
		}
	}

	/**
	 * Rejects a step that cannot see its own input. A prompt is rendered as a literal
	 * template, so an input type whose variable the prompt never names is only a
	 * blackboard binding — it is never sent to the model, and the step answers every
	 * distinct request with the same call. The check fires only when <em>none</em> of the
	 * declared inputs is named, so a step that ignores one of several inputs, or declares
	 * none at all, still validates.
	 * @param step the step to inspect
	 * @param issues the issues to add to when the step's prompt names none of its inputs
	 */
	private void checkDeclaredInputsReachPrompt(ActionStepSpec step, List<ValidationIssue> issues) {
		if (step.inputTypeNames().isEmpty() || step.prompt() == null || step.prompt().isBlank()) {
			// A step with no prompt is already reported by checkPromptReferences.
			return;
		}
		Set<String> namedVars = new HashSet<>();
		Matcher matcher = PROMPT_REF.matcher(step.prompt());
		while (matcher.find()) {
			namedVars.add(matcher.group(1));
		}
		for (String input : step.inputTypeNames()) {
			if (namedVars.contains(decapitalize(shortName(input)))) {
				return;
			}
		}
		issues.add(ValidationIssue.of("PROMPT_IGNORES_DECLARED_INPUT",
				"action '" + step.name() + "' declares input type(s) " + step.inputTypeNames()
						+ " but its prompt interpolates none of them, so the input never reaches the model",
				"steps/" + step.name() + ".yml"));
	}

	// --- helpers --------------------------------------------------------------

	private static String shortName(String typeName) {
		int idx = typeName.lastIndexOf('.');
		return (idx >= 0) ? typeName.substring(idx + 1) : typeName;
	}

	private static String decapitalize(String name) {
		if (name == null || name.isEmpty()) {
			return name;
		}
		return Character.toLowerCase(name.charAt(0)) + name.substring(1);
	}

}
