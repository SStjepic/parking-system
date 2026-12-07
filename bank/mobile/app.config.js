const copy = require('./src/content/en.json');

module.exports = ({ config }) => ({
  ...config,
  name: copy.app.name,
  plugins: config.plugins.map((plugin) =>
    Array.isArray(plugin) && plugin[0] === 'expo-camera'
      ? [plugin[0], { ...plugin[1], cameraPermission: copy.app.cameraPermission }]
      : plugin),
});
