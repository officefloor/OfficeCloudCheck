import { defineConfig } from 'vite';
import officecloud from '@officefloor/officecloud-vite';

// The plugin writes the front end's infrastructure into dist/.officecloud
export default defineConfig({
  plugins: [officecloud({ component: 'check-web' })]
});
