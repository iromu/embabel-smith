/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { createApp } from 'vue'
import { Quasar } from 'quasar'
import 'quasar/src/css/index.sass'
import '@vue-flow/core/dist/style.css'
import '@vue-flow/core/dist/theme-default.css'
import './assets/admin.css'

import App from './App.vue'

const app = createApp(App)
// `dark: true` is the only thing that puts the app in dark mode: Quasar's components read
// $q.dark.isActive and append their own dark classes; toggling the body class by hand
// leaves them on their compiled light colors.
app.use(Quasar, { config: { dark: true } })
app.mount('#app')
