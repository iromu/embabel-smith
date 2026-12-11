/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */


import { createRouter, createWebHistory } from 'vue-router'

import ProcessWorkspace from './panes/ProcessWorkspace.vue'
import RunPane from './panes/RunPane.vue'
import AuthorPane from './panes/AuthorPane.vue'
import ComposePane from './panes/ComposePane.vue'
import RetrievePane from './panes/RetrievePane.vue'
import EvalPane from './panes/EvalPane.vue'
import LifecyclePane from './panes/LifecyclePane.vue'
import SecurityPane from './panes/SecurityPane.vue'
import TrustPane from './panes/TrustPane.vue'
import TracesPane from './panes/TracesPane.vue'
import AutoImprovePane from './panes/AutoImprovePane.vue'
import RemotePane from './panes/RemotePane.vue'
import ScalePane from './panes/ScalePane.vue'
import StoragePane from './panes/StoragePane.vue'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    // `meta.canvas` is the shell's own answer to "is this route the canvas?". The two records below
    // are it; every pane record is left bare, and components/PaneSurface.vue floats the pane that
    // matches one over the canvas, so a deep link (/eval, /storage, …) keeps working.
    { path: '/', name: 'process', component: ProcessWorkspace, meta: { canvas: true } },
    { path: '/process', name: 'process-alt', component: ProcessWorkspace, meta: { canvas: true } },
    { path: '/run', name: 'run', component: RunPane },
    { path: '/author', name: 'author', component: AuthorPane },
    { path: '/compose', name: 'compose', component: ComposePane },
    { path: '/retrieve', name: 'retrieve', component: RetrievePane },
    { path: '/eval', name: 'eval', component: EvalPane },
    { path: '/lifecycle', name: 'lifecycle', component: LifecyclePane },
    { path: '/security', name: 'security', component: SecurityPane },
    { path: '/trust', name: 'trust', component: TrustPane },
    { path: '/traces', name: 'traces', component: TracesPane },
    { path: '/improve', name: 'improve', component: AutoImprovePane },
    { path: '/remote', name: 'remote', component: RemotePane },
    { path: '/scale', name: 'scale', component: ScalePane },
    { path: '/storage', name: 'storage', component: StoragePane },
  ],
})
