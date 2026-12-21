/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The fleet metrics under jsdom: the headline tiles read off the served view, the sampled event
 * flow draws as a line over the ring, the run buckets draw as bars with the failures marked on
 * top, and the empty state holds while the server is still collecting samples.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import FleetMetrics from '../components/FleetMetrics.vue'
import type { MetricSample, MetricsView, RunMinute } from '../api/types'

const NOW = '2026-12-18T22:00:00.000Z'

function sample(overrides: Partial<MetricSample> = {}): MetricSample {
  return { at: NOW, eventsPerMinute: 0, activeRuns: 0, ...overrides }
}

function metrics(overrides: Partial<MetricsView> = {}): MetricsView {
  return {
    samples: [],
    runs: [],
    tiles: { eventsPerMinute: 0, activeRuns: 0, runtimesUp: 0, runtimesTotal: 0, failedLastHour: 0 },
    asOf: NOW,
    ...overrides,
  }
}

describe('FleetMetrics', () => {
  it('holds the empty state while the server collects samples', () => {
    const wrapper = mount(FleetMetrics, { props: { metrics: null } })
    expect(wrapper.find('[data-test="metrics-empty"]').exists()).toBe(true)

    const empty = mount(FleetMetrics, { props: { metrics: metrics() } })
    expect(empty.find('[data-test="metrics-empty"]').exists()).toBe(true)
    expect(empty.find('[data-test="metrics-tiles"]').exists()).toBe(false)
  })

  it('reads the headline tiles off the served view', () => {
    const wrapper = mount(FleetMetrics, {
      props: {
        metrics: metrics({
          samples: [sample({ eventsPerMinute: 12, activeRuns: 2 })],
          tiles: { eventsPerMinute: 12, activeRuns: 2, runtimesUp: 1, runtimesTotal: 2, failedLastHour: 0 },
        }),
      },
    })

    const tiles = wrapper.findAll('[data-test="metrics-tiles"] .metrics__tile')
    expect(tiles).toHaveLength(4)
    expect(tiles[0]!.text()).toContain('12')
    expect(tiles[2]!.text()).toContain('1/2')
  })

  it('warns on the failure tile when an hour carries failures', () => {
    const wrapper = mount(FleetMetrics, {
      props: {
        metrics: metrics({
          samples: [sample()],
          tiles: { eventsPerMinute: 0, activeRuns: 0, runtimesUp: 1, runtimesTotal: 1, failedLastHour: 3 },
        }),
      },
    })

    const tiles = wrapper.findAll('[data-test="metrics-tiles"] .metrics__tile')
    expect(tiles[3]!.find('.metrics__value--warn').exists()).toBe(true)
    expect(tiles[3]!.text()).toContain('3')
  })

  it('draws the sampled event flow as a line over the ring', () => {
    const wrapper = mount(FleetMetrics, {
      props: {
        metrics: metrics({
          samples: [
            sample({ at: '2026-12-18T21:55:00.000Z', eventsPerMinute: 4 }),
            sample({ at: '2026-12-18T21:58:00.000Z', eventsPerMinute: 9 }),
            sample({ eventsPerMinute: 1 }),
          ],
        }),
      },
    })

    expect(wrapper.find('.metrics__line').exists()).toBe(true)
    expect(wrapper.find('.metrics__head').exists()).toBe(true)
    expect(wrapper.find('[data-test="metrics-events-chart"]').exists()).toBe(true)
  })

  it('draws the run buckets as bars with the failures marked on top', () => {
    const runs: RunMinute[] = [{ minute: NOW, started: 3, completed: 2, failed: 1 }]
    const wrapper = mount(FleetMetrics, {
      props: { metrics: metrics({ samples: [sample()], runs }) },
    })

    const bars = wrapper.findAll('[data-test="metrics-runs-chart"] .metrics__bar')
    expect(bars.some((bar) => bar.classes().includes('metrics__bar--completed'))).toBe(true)
    expect(bars.some((bar) => bar.classes().includes('metrics__bar--failed'))).toBe(true)
    expect(wrapper.find('[data-test="metrics-runs-chart"]').text()).toContain('now')
  })

  it('says so when no run started in the window', () => {
    const wrapper = mount(FleetMetrics, {
      props: { metrics: metrics({ samples: [sample()] }) },
    })

    expect(wrapper.find('[data-test="metrics-runs-chart"]').text()).toContain('No runs in the last ten minutes')
  })

  it('drops the tiles when the caller asks for the history alone', () => {
    const wrapper = mount(FleetMetrics, {
      props: {
        metrics: metrics({
          samples: [sample({ eventsPerMinute: 12 })],
          tiles: { eventsPerMinute: 12, activeRuns: 2, runtimesUp: 1, runtimesTotal: 1, failedLastHour: 0 },
        }),
        tiles: false,
      },
    })

    expect(wrapper.find('[data-test="metrics-tiles"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="metrics-events-chart"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="metrics-runs-chart"]').exists()).toBe(true)
  })
})
