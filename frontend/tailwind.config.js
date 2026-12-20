/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        espresso: 'var(--color-espresso)',
        roast: 'var(--color-roast)',
        caramel: 'var(--color-caramel)',
        cream: 'var(--color-cream)',
        foam: 'var(--color-foam)',
        sage: 'var(--color-sage)',
        brick: 'var(--color-brick)',
      },
      fontFamily: {
        heading: ['Fraunces', 'serif'],
        sans: ['Be Vietnam Pro', 'sans-serif'],
      },
    },
  },
  plugins: [],
}
