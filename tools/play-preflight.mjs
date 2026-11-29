#!/usr/bin/env node
// Account discovery only: OAuth and GET requests; never creates Play edits.
import {readFile, stat} from 'node:fs/promises';
import {createSign} from 'node:crypto';
import {fileURLToPath} from 'node:url';

const profile = JSON.parse(await readFile(new URL('../store/play-account.json', import.meta.url), 'utf8'));
const args = process.argv.slice(2);
if (args.some(arg => arg !== '--online') || args.length > 1) {
  console.error('Uso: node tools/play-preflight.mjs [--online]');
  process.exit(1);
}
const online = args.includes('--online');
const tokenUrl = 'https://oauth2.googleapis.com/token';
const api = 'https://androidpublisher.googleapis.com/androidpublisher/v3';
const expectedProject = profile.googleCloudProject;
const checks = [];

async function probe(token, packageName) {
  const response = await fetch(`${api}/applications/${packageName}/deviceTierConfigs?pageSize=1`, {
    headers: {Authorization: `Bearer ${token}`},
    redirect: 'error', signal: AbortSignal.timeout(30000),
  });
  // Do not persist response bodies, tokens, request headers or personal data.
  await response.body?.cancel();
  return {packageName, http: response.status, readable: response.ok};
}

for (const role of ['test', 'production']) {
  const ref = profile.publishers[role];
  const result = {role, clientEmail: ref.clientEmail, localCredentials: false};
  checks.push(result);
  try {
    const metadata = await stat(ref.credentialsFile);
    if (!metadata.isFile() || (metadata.mode & 0o077)) throw new Error('private_file_required');
    const credentials = JSON.parse(await readFile(ref.credentialsFile, 'utf8'));
    if (credentials.type !== 'service_account' || credentials.token_uri !== tokenUrl ||
        credentials.project_id !== expectedProject || credentials.client_email !== ref.clientEmail ||
        !credentials.private_key) throw new Error('identity_mismatch');
    result.localCredentials = true;
    if (!online) continue;
    const now = Math.floor(Date.now() / 1000);
    const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
    const input = `${encode({alg: 'RS256', typ: 'JWT'})}.${encode({
      iss: credentials.client_email, scope: 'https://www.googleapis.com/auth/androidpublisher',
      aud: tokenUrl, iat: now - 10, exp: now + 300,
    })}`;
    const signature = createSign('RSA-SHA256').update(input).sign(credentials.private_key, 'base64url');
    const auth = await fetch(tokenUrl, {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(30000),
      body: new URLSearchParams({grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${input}.${signature}`}),
    });
    result.oauthHttp = auth.status;
    if (!auth.ok) { await auth.body?.cancel(); continue; }
    const token = (await auth.json()).access_token;
    if (typeof token !== 'string' || !token) throw new Error('token_missing');
    result.apps = [];
    for (const packageName of [profile.referencePackage, profile.packageName]) {
      result.apps.push(await probe(token, packageName));
    }
  } catch (error) {
    const allowed = ['private_file_required', 'identity_mismatch', 'token_missing'];
    result.error = allowed.includes(error.message) ? error.message :
      ['ENOENT', 'EACCES'].includes(error.code) ? error.code : 'check_failed';
  }
}

const report = {
  checkedAt: new Date().toISOString(), mode: online ? 'google-read-only' : 'local-only',
  profile: fileURLToPath(new URL('../store/play-account.json', import.meta.url)),
  packageName: profile.packageName, checks,
  publishingReady: false,
  limitations: [
    'HTTP 2xx verifies read access only, not release permission or common developer account ownership.',
    'HTTP 403/404 cannot distinguish missing app from insufficient permissions.',
    'Developer account ID and ECOBOT enrollment must be verified in Play Console.',
    'The ACC runner accepts only Diylogic; ECOBOT uses tools/play_release.py through SchoolAssistant.',
    'Publication requires the signed candidate, Play declarations and hardware evidence to pass the ECOBOT release checks.',
  ],
};
console.log(JSON.stringify(report, null, 2));
// 2 means prerequisites remain open, including when read probes succeed.
process.exitCode = checks.some(check => check.error || !check.localCredentials) ? 1 : 2;
