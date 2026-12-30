const path = require('node:path');
const fs = require('node:fs');
const {getDefaultConfig, mergeConfig} = require('@react-native/metro-config');

const source = path.join(__dirname, 'react-native-ui');
const modules = fs.realpathSync(path.join(__dirname, 'node_modules'));

module.exports = mergeConfig(getDefaultConfig(__dirname), {
  projectRoot: source,
  watchFolders: [modules],
  resolver: {
    nodeModulesPaths: [modules],
  },
});
