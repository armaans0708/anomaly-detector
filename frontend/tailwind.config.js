/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        // Dark ops-tool palette
        surface: {
          DEFAULT: '#0f172a',
          card:    '#1e293b',
          raised:  '#334155',
        },
        accent: {
          green:  '#22c55e',
          yellow: '#eab308',
          orange: '#f97316',
          red:    '#ef4444',
          blue:   '#3b82f6',
          cyan:   '#06b6d4',
        },
      },
      fontFamily: {
        mono: ['JetBrains Mono', 'Fira Code', 'Consolas', 'monospace'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
      },
      animation: {
        'pulse-slow':    'pulse 3s cubic-bezier(0.4, 0, 0.6, 1) infinite',
        'slide-in-top':  'slideInTop 0.4s ease-out',
        'fade-in':       'fadeIn 0.3s ease-out',
      },
      keyframes: {
        slideInTop: {
          '0%':   { transform: 'translateY(-100%)', opacity: '0' },
          '100%': { transform: 'translateY(0)',      opacity: '1' },
        },
        fadeIn: {
          '0%':   { opacity: '0' },
          '100%': { opacity: '1' },
        },
      },
    },
  },
  plugins: [],
};
