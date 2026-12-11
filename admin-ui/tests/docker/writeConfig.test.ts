import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

const script = resolve(__dirname, '../../docker/40-write-config.sh');

describe('docker/40-write-config.sh', () => {
  let dir: string;
  let file: string;

  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), 'admin-ui-config-'));
    file = join(dir, 'config.js');
    writeFileSync(file, 'window.__APP_CONFIG__ = {};\n');
  });

  afterEach(() => {
    rmSync(dir, { recursive: true, force: true });
  });

  function run(env: Record<string, string>) {
    return spawnSync('sh', [script], {
      env: { PATH: process.env.PATH ?? '', CONFIG_FILE: file, ...env },
      encoding: 'utf8',
    });
  }

  /** Evaluates the written file the way the browser does and returns the settings it defines. */
  function settingsOf(path: string): unknown {
    const holder: { __APP_CONFIG__?: unknown } = {};
    new Function('window', readFileSync(path, 'utf8'))(holder);
    return holder.__APP_CONFIG__;
  }

  const all = { KEYCLOAK_URL: 'http://localhost:18180', KEYCLOAK_REALM: 'authservice', KEYCLOAK_CLIENT_ID: 'auth-service-admin-ui' };

  it('writes the three settings from the environment', () => {
    const result = run(all);

    expect(result.status).toBe(0);
    expect(settingsOf(file)).toEqual({
      keycloakUrl: 'http://localhost:18180',
      keycloakRealm: 'authservice',
      keycloakClientId: 'auth-service-admin-ui',
    });
  });

  it.each(['KEYCLOAK_URL', 'KEYCLOAK_REALM', 'KEYCLOAK_CLIENT_ID'])('exits naming %s when it is unset', (name) => {
    const { [name]: _omitted, ...others } = all as Record<string, string>;

    const result = run(others);

    expect(result.status).not.toBe(0);
    expect(result.stderr).toContain(name);
    expect(readFileSync(file, 'utf8')).toBe('window.__APP_CONFIG__ = {};\n');
  });

  it('exits naming the variable when it is empty', () => {
    const result = run({ ...all, KEYCLOAK_REALM: '' });

    expect(result.status).not.toBe(0);
    expect(result.stderr).toContain('KEYCLOAK_REALM');
  });

  it('keeps quotes, backslashes and markup in a value from breaking out of the string', () => {
    const tricky = 'a"b\\c</script>';

    const result = run({ ...all, KEYCLOAK_CLIENT_ID: tricky });

    expect(result.status).toBe(0);
    expect(settingsOf(file)).toMatchObject({ keycloakClientId: tricky });
    expect(readFileSync(file, 'utf8')).not.toContain('</script>');
  });
});
