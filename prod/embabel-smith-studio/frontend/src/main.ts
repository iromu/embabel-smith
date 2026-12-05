/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { createApp } from 'vue'
import { Quasar, Notify } from 'quasar'
import 'quasar/src/css/index.sass'
import '@quasar/extras/material-icons/material-icons.css'
import '@vue-flow/core/dist/style.css'
import '@vue-flow/core/dist/theme-default.css'
import './assets/global.css'
import './assets/shell.css'

import App from './App.vue'
import { router } from './router'

const app = createApp(App)
app.use(router)
// `dark: true` is the only thing that puts the studio in dark mode. Quasar's components read
// $q.dark.isActive and append their own `--dark`/`q-dark` classes; toggling the `body--dark`
// class by hand leaves $q.dark.isActive false, so every component keeps its compiled light
// colors (field text is rgba(0,0,0,.87)) while the page background goes dark. The plugin also
// manages the body class, so index.html's `body--dark` only prevents a flash before mount.
app.use(Quasar, { config: { dark: true }, plugins: { Notify } })
app.mount('#app')
