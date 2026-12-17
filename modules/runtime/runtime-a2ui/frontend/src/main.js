import { createApp } from 'vue'
// The surface renderer's markup carries cpk: utility classes; the sheet ships with the package.
import '@copilotkit/vue/styles.css'
// The standard Chart component draws itself with chart.js only when this plugin has provided the
// loader; without it a chart falls back to rendering its data as a table.
import { GenerativeUIChart } from '@copilotkit/vue/v2/generative-ui/chart'
import App from './App.vue'

createApp(App).use(GenerativeUIChart).mount('#app')
