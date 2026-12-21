/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The run detail under jsdom: the run head names the run, its goal and its status, the
 * sub-tabs switch between the timeline and the canvas, the back link returns to the runs
 * table, and the stage says it is loading until the flow arrives.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import RunDetailView from '../views/RunDetailView.vue'
import { flow } from './fixtures'

// jsdom has no ResizeObserver; Vue Flow needs it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

describe('RunDetailView', () => {
  it('names the run in its head', () => {
    const wrapper = mount(RunDetailView, { props: { flow: flow() } })

    expect(wrapper.find('[data-test="run-head"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="run-head"]').text()).toContain('run-1')
    expect(wrapper.find('[data-test="run-head"]').text()).toContain('briefDone')
    expect(wrapper.find('[data-test="run-head-status"]').text()).toBe('running')
    expect(wrapper.find('[data-test="run-head-live"]').exists()).toBe(true)
  })

  it('opens on the timeline and switches to the canvas on its sub-tab', async () => {
    const wrapper = mount(RunDetailView, { props: { flow: flow() } })

    expect(wrapper.find('[data-test="step-timeline"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="flow-canvas"]').exists()).toBe(false)

    await wrapper.find('[data-test="run-subtab"][data-tab="canvas"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="flow-canvas"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="step-timeline"]').exists()).toBe(false)
  })

  it('says it is loading while the flow has not arrived', () => {
    const wrapper = mount(RunDetailView, { props: { flow: null } })

    expect(wrapper.find('[data-test="run-loading"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="run-head"]').exists()).toBe(false)
  })

  it('emits back when the back link is picked', async () => {
    const wrapper = mount(RunDetailView, { props: { flow: flow() } })

    await wrapper.find('[data-test="run-back"]').trigger('click')

    expect(wrapper.emitted('back')).toHaveLength(1)
  })
})
