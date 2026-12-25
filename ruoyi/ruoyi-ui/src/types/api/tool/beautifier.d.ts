// js-beautify 1.15.4 does not bundle TypeScript declarations.
declare module 'js-beautify' {
  const beautifier: {
    html(source: string, options?: Readonly<Record<string, string | number | boolean>>): string
  }
  export default beautifier
}
