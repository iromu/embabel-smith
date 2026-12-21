import { createApp } from 'vue'
// The official renderer: importing it registers the <a2ui-surface> element the shell draws
// each surface turn with.
import '@a2ui/lit'
import App from './App.vue'

createApp(App).mount('#app')
