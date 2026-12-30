// Renders an agent specification, passed as JSON on stdin, as a mermaid flowchart in the
// studio's graph language: an agent node planning its steps, domain types as their own
// nodes, framework inputs as entries, referenced skills, and the goal hanging off the
// type that carries its output. The studio's kind hues arrive as classDef fills and
// strokes, each fill a dark tint of its border. Runs on GraalJS (the runtime's engine)
// and on Node alike: plain script, no host APIs beyond the `stdin` binding. An input
// carrying an `agents` array is a multi-agent specification and is drawn merged, the way
// the studio draws one.
'use strict';

const KIND = {
	agent: { stroke: '#b493ff', fill: '#2b233d' },
	step: { stroke: '#6aa9ff', fill: '#19293d' },
	type: { stroke: '#ffb066', fill: '#3d2a18' },
	entry: { stroke: '#58cfe0', fill: '#153236' },
	skill: { stroke: '#5fe3a1', fill: '#173627' },
	goal: { stroke: '#ff7fb0', fill: '#3d1e2a' },
};

const EDGE_COLOR = { TYPE: '#ffb066', PLAN: '#b493ff', SKILL: '#5fe3a1' };

// The built-in Embabel types a spec need not declare — the same set the studio's
// workspace model and the backend validator accept.
const FRAMEWORK_TYPES = new Set([
	'UserInput',
	'com.embabel.agent.domain.io.UserInput',
	'SystemInput',
	'com.embabel.agent.domain.io.SystemInput',
	'BackgroundMessage',
	'com.embabel.agent.spec.model.BackgroundMessage',
	'AssistantMessage',
	'com.embabel.chat.AssistantMessage',
]);

function isFramework(name) {
	return FRAMEWORK_TYPES.has(name);
}

function shortName(name) {
	const dot = name.lastIndexOf('.');
	return dot === -1 ? name : name.slice(dot + 1);
}

function ident(kind, name) {
	return kind + '_' + String(name).replace(/[^A-Za-z0-9]+/g, '_');
}

function label(text) {
	return String(text).replace(/\\/g, '\\\\').replace(/"/g, '\\"');
}

// Declared types first in the spec's own order, then any type a step mentions without
// declaring, then the goal's output type — the studio's enumeration, edge for edge.
function domainTypes(spec) {
	const names = [];
	const add = (name) => {
		if (name && !names.includes(name)) {
			names.push(name);
		}
	};
	for (const type of spec.types || []) {
		add(type.name);
	}
	for (const step of spec.steps || []) {
		add(step.outputTypeName);
		for (const input of step.inputTypeNames || []) {
			add(input);
		}
	}
	add((spec.goal || {}).outputTypeName);
	return names;
}

function renderSpecDiagram(spec) {
	const steps = spec.steps || [];
	const types = domainTypes(spec);
	const producer = new Map();
	for (const step of steps) {
		if (step.outputTypeName && !producer.has(step.outputTypeName)) {
			producer.set(step.outputTypeName, step.name);
		}
	}
	const consumed = new Set();
	for (const step of steps) {
		for (const input of step.inputTypeNames || []) {
			consumed.add(input);
		}
	}
	const produced = new Set(producer.keys());
	const skills = [];
	for (const step of steps) {
		for (const reference of step.references || []) {
			if (!skills.includes(reference)) {
				skills.push(reference);
			}
		}
	}

	const nodes = [{ id: ident('agent', spec.name), kind: 'agent', title: spec.name }];
	for (const step of steps) {
		nodes.push({ id: ident('step', step.name), kind: 'step', title: step.name });
	}
	// The id each type's node actually got: an entry node is not a type node, and an
	// edge naming the wrong prefix would draw a phantom node beside the real one.
	const typeNodeId = new Map();
	for (const name of types) {
		// A framework type is an entry only when a step reads it and no step produces it;
		// one a step outputs is a type node, or an entry badge would claim a start the
		// run does not have.
		const entry = isFramework(name) && consumed.has(name) && !produced.has(name);
		const id = ident(entry ? 'entry' : 'type', name);
		typeNodeId.set(name, id);
		nodes.push({ id, kind: entry ? 'entry' : 'type', title: entry ? shortName(name) : name });
	}
	for (const name of skills) {
		nodes.push({ id: ident('skill', name), kind: 'skill', title: name });
	}
	nodes.push({ id: ident('goal', spec.goal.name), kind: 'goal', title: spec.goal.name });

	const edges = [];
	for (const step of steps) {
		edges.push({ source: ident('agent', spec.name), target: ident('step', step.name), dash: true, port: 'PLAN' });
	}
	for (const name of types) {
		const from = producer.get(name);
		if (from !== undefined) {
			edges.push({ source: ident('step', from), target: typeNodeId.get(name), dash: false, port: 'TYPE' });
		}
		for (const step of steps) {
			if ((step.inputTypeNames || []).includes(name)) {
				edges.push({ source: typeNodeId.get(name), target: ident('step', step.name), dash: false, port: 'TYPE' });
			}
		}
	}
	for (const name of skills) {
		for (const step of steps) {
			if ((step.references || []).includes(name)) {
				edges.push({ source: ident('skill', name), target: ident('step', step.name), dash: true, port: 'SKILL' });
			}
		}
	}
	edges.push({
		source: typeNodeId.get(spec.goal.outputTypeName),
		target: ident('goal', spec.goal.name),
		dash: false,
		port: 'TYPE',
	});

	return graphLines(nodes, edges).join('\n');
}

// The shared emission: node lines, edge lines, then the kind-hue classDefs, the class
// assignments and the link styles in the studio's port colours.
function graphLines(nodes, edges) {
	const lines = ['flowchart LR'];
	for (const node of nodes) {
		lines.push(`    ${node.id}("${label(node.title)}")`);
	}
	for (const edge of edges) {
		lines.push(`    ${edge.source} ${edge.dash ? '-.->' : '-->'} ${edge.target}`);
	}
	const used = new Set(nodes.map((node) => node.kind));
	for (const kind of Object.keys(KIND)) {
		if (used.has(kind)) {
			lines.push(`    classDef ${kind} fill:${KIND[kind].fill},stroke:${KIND[kind].stroke},color:#e8edf6`);
		}
	}
	for (const kind of Object.keys(KIND)) {
		const ids = nodes.filter((node) => node.kind === kind).map((node) => node.id);
		if (ids.length) {
			lines.push(`    class ${ids.join(',')} ${kind}`);
		}
	}
	edges.forEach((edge, index) => {
		lines.push(`    linkStyle ${index} stroke:${EDGE_COLOR[edge.port]}`);
	});
	return lines;
}

// The merged graph the studio's multiAgentSpecToGraph draws: every member's agent and its
// steps, type names shared across agent boundaries so a hand-off type is one node fed by one
// member and read by another, the same entry rule, and each member's goal hanging off the
// type carrying its output.
function renderMultiAgentDiagram(spec) {
	const members = spec.agents || [];
	const nodes = [];
	const edges = [];
	const steps = [];
	const typeNames = [];
	const skillNames = [];
	const add = (list, name) => {
		if (name && !list.includes(name)) {
			list.push(name);
		}
	};
	const producer = new Map();
	for (const member of members) {
		for (const type of member.types || []) {
			add(typeNames, type.name);
		}
		nodes.push({ id: ident('agent', member.name), kind: 'agent', title: member.name });
		for (const step of member.steps || []) {
			// Step ids carry the member's name: two members may name a step the same.
			const stepId = ident('step', `${member.name}:${step.name}`);
			steps.push({ id: stepId, step });
			nodes.push({ id: stepId, kind: 'step', title: step.name });
			if (step.outputTypeName && !producer.has(step.outputTypeName)) {
				producer.set(step.outputTypeName, stepId);
			}
			add(typeNames, step.outputTypeName);
			for (const input of step.inputTypeNames || []) {
				add(typeNames, input);
			}
			for (const reference of step.references || []) {
				add(skillNames, reference);
			}
		}
		add(typeNames, (member.goal || {}).outputTypeName);
	}
	const produced = new Set(producer.keys());
	const consumed = new Set(steps.map((entry) => entry.step).flatMap((step) => step.inputTypeNames || []));
	const typeNodeId = new Map();
	for (const name of typeNames) {
		const entry = isFramework(name) && consumed.has(name) && !produced.has(name);
		const id = ident(entry ? 'entry' : 'type', name);
		typeNodeId.set(name, id);
		nodes.push({ id, kind: entry ? 'entry' : 'type', title: entry ? shortName(name) : name });
	}
	for (const name of skillNames) {
		nodes.push({ id: ident('skill', name), kind: 'skill', title: name });
	}
	for (const member of members) {
		if (member.goal) {
			nodes.push({ id: ident('goal', member.goal.name), kind: 'goal', title: member.goal.name });
		}
	}
	for (const member of members) {
		for (const step of member.steps || []) {
			edges.push({
				source: ident('agent', member.name),
				target: ident('step', `${member.name}:${step.name}`),
				dash: true,
				port: 'PLAN',
			});
		}
	}
	for (const name of typeNames) {
		const from = producer.get(name);
		if (from !== undefined) {
			edges.push({ source: from, target: typeNodeId.get(name), dash: false, port: 'TYPE' });
		}
		for (const entry of steps) {
			if ((entry.step.inputTypeNames || []).includes(name)) {
				edges.push({ source: typeNodeId.get(name), target: entry.id, dash: false, port: 'TYPE' });
			}
		}
	}
	for (const name of skillNames) {
		for (const entry of steps) {
			if ((entry.step.references || []).includes(name)) {
				edges.push({ source: ident('skill', name), target: entry.id, dash: true, port: 'SKILL' });
			}
		}
	}
	for (const member of members) {
		const outputType = (member.goal || {}).outputTypeName;
		if (outputType) {
			edges.push({
				source: typeNodeId.get(outputType),
				target: ident('goal', member.goal.name),
				dash: false,
				port: 'TYPE',
			});
		}
	}
	return graphLines(nodes, edges).join('\n');
}

// GraalJS hands the guest its input as the `stdin` binding; Node has no such binding and
// reads the descriptor instead. Neither path reaches the other's API.
function readInput() {
	if (typeof stdin === 'string' && stdin.length) {
		return stdin;
	}
	if (typeof require === 'function') {
		return require('fs').readFileSync(0, 'utf8');
	}
	return '';
}

const input = readInput();
if (input.trim()) {
	const spec = JSON.parse(input);
	console.log(Array.isArray(spec.agents) ? renderMultiAgentDiagram(spec) : renderSpecDiagram(spec));
}
if (typeof module !== 'undefined' && module.exports) {
	module.exports = { renderSpecDiagram, renderMultiAgentDiagram };
}
