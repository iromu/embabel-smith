import { createApp } from 'vue'
import App from './App.vue'
// The chat components' markup carries cpk: utility classes; the sheet ships with the package.
import '@copilotkit/vue/styles.css'
// The A2UI renderer draws each surface with <a2ui-surface>; importing the package registers
// the custom element.
import '@a2ui/lit'

createApp(App).mount('#app')
