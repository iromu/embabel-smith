/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The flow gauge under jsdom: the value rides on the dial, the needle sweeps from rest at the
 * left rim to full at the right, the value arc is clipped to the fraction, and the dial glows
 * only while information is flowing.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import FlowGauge from '../components/FlowGauge.vue'

describe('FlowGauge', () => {
  it('carries the reading on the dial', () => {
    const wrapper = mount(FlowGauge, { props: { value: 12 } })

    expect(wrapper.find('[data-test="flow-gauge"]').attributes('data-value')).toBe('12')
    expect(wrapper.find('.gauge__num').text()).toBe('12')
  })

  it('rests the needle at the left rim at zero and sweeps it right at full scale', () => {
    const atRest = mount(FlowGauge, { props: { value: 0 } })
    const needle = atRest.find('.gauge__needle')
    // At rest the needle lies along the left rim: x at the rim, y at the hub.
    expect(Number(needle.attributes('x2'))).toBeCloseTo(24, 5)
    expect(Number(needle.attributes('y2'))).toBeCloseTo(48, 5)

    const atFull = mount(FlowGauge, { props: { value: 30 } })
    const fullNeedle = atFull.find('.gauge__needle')
    expect(Number(fullNeedle.attributes('x2'))).toBeCloseTo(72, 5)
    expect(Number(fullNeedle.attributes('y2'))).toBeCloseTo(48, 5)
  })

  it('clips the value arc to the fraction of the scale', () => {
    const half = mount(FlowGauge, { props: { value: 15 } })
    const dash = half.find('.gauge__value').attributes('stroke-dasharray') ?? ''
    const drawn = Number(dash.split(' ')[0])
    // Half of the half-circle arc: pi * 34 / 2.
    expect(drawn).toBeCloseTo((Math.PI * 34) / 2, 0)

    const over = mount(FlowGauge, { props: { value: 999 } })
    const overDash = over.find('.gauge__value').attributes('stroke-dasharray') ?? ''
    expect(Number(overDash.split(' ')[0])).toBeCloseTo(Math.PI * 34, 0)
  })

  it('glows only while information is flowing', () => {
    const quiet = mount(FlowGauge, { props: { value: 12 } })
    expect(quiet.find('.gauge').classes()).not.toContain('gauge--flowing')

    const flowing = mount(FlowGauge, { props: { value: 12, flowing: true } })
    expect(flowing.find('.gauge').classes()).toContain('gauge--flowing')
  })
})
