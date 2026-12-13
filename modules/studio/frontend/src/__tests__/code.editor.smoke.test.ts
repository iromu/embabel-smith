// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import CodeEditor from '../components/CodeEditor.vue'

describe('CodeEditor (real CodeMirror) smoke', () => {
  it('mounts, shows the document, and swaps language on prop change', async () => {
    const wrapper = mount(CodeEditor, {
      attachTo: document.body,
      props: { content: '# heading', lang: 'markdown' },
    })
    await new Promise((r) => setTimeout(r, 0))

    expect(wrapper.find('.cm-editor').exists()).toBe(true)
    expect(wrapper.find('.cm-content').text()).toContain('heading')

    await wrapper.setProps({ lang: 'javascript', content: 'const a = 1' })
    await new Promise((r) => setTimeout(r, 0))
    expect(wrapper.find('.cm-content').text()).toContain('const a = 1')

    document.body.innerHTML = ''
  })
})
