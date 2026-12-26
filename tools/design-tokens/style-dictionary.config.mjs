// Style Dictionary v4 config (dev/test tooling only, NOT wired into the
// Android or Desktop runtime build). Generates, from tokens.json:
//   dist/tokens.css          - CSS custom properties (Desktop px = dp)
//   dist/UiTokens.java.txt   - Android constant declarations to diff
//                              against Ui.java by hand before adopting
// Run (after a dev-only install, see docs/TOOLS-1.9.8.md):
//   npx style-dictionary build --config tools/design-tokens/style-dictionary.config.mjs
export default {
  source: ['tools/design-tokens/tokens.json'],
  platforms: {
    css: {
      transformGroup: 'css',
      buildPath: 'tools/design-tokens/dist/',
      files: [{ destination: 'tokens.css', format: 'css/variables' }],
    },
    android: {
      buildPath: 'tools/design-tokens/dist/',
      files: [{
        destination: 'UiTokens.java.txt',
        format: 'android/objects',
      }],
    },
  },
};
