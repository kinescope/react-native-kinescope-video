/// <reference types="node" />
import { describe, expect, it } from '@jest/globals';
import { readFileSync } from 'fs';
import { join } from 'path';

const root = join(__dirname, '..', '..');
const { version } = JSON.parse(
  readFileSync(join(root, 'package.json'), 'utf8')
);

describe('package version in the native code', () => {
  it('iOS: ios/KinescopeVersion.swift (scripts/sync-version.js)', () => {
    const swift = readFileSync(
      join(root, 'ios', 'KinescopeVersion.swift'),
      'utf8'
    );
    expect(swift).toContain(`static let version = "${version}"`);
  });

  it('Android: android/build.gradle reads package.json', () => {
    const gradle = readFileSync(join(root, 'android', 'build.gradle'), 'utf8');
    expect(gradle).toContain('parse(file("../package.json")).version');
    expect(gradle).toContain('"PACKAGE_VERSION"');
  });
});
