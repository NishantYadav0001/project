/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        canvas: '#070b12',
        panel: '#0d1420',
      },
      boxShadow: {
        glow: '0 0 32px rgba(16, 185, 129, 0.12)',
      },
    },
  },
  plugins: [],
}
