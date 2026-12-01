#!/usr/bin/env node
// Writes the package version into the native code that cannot read package.json at build time.
// Runs from the `version` npm script, so `npm version <x>` keeps them in step.
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..');
const { version } = require(path.join(root, 'package.json'));
const file = path.join(root, 'ios', 'KinescopeVersion.swift');
const source = fs.readFileSync(file, 'utf8');
const updated = source.replace(
  /static let version = "[^"]*"/,
  `static let version = "${version}"`
);
if (updated !== source) {
  fs.writeFileSync(file, updated);
  console.log(`ios/KinescopeVersion.swift: ${version}`);
}
