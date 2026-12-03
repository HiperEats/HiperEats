import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // In development, API calls go to the backend running locally.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/setupTests.js',
    // "npm run coverage" (CI): coverage of the application code in coverage/lcov.info, which
    // SonarCloud reads (sonar-project.properties). The paths in it are relative to the repository
    // root (frontend/src/...), because SonarCloud analyses the whole repository from there.
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{js,jsx}'],
      exclude: ['src/**/*.test.{js,jsx}', 'src/setupTests.js', 'src/test/**'],
      reporter: [
        'text',
        ['lcovonly', { projectRoot: fileURLToPath(new URL('..', import.meta.url)) }],
      ],
    },
  },
})
