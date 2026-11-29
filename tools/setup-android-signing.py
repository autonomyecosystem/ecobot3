#!/usr/bin/env python3
"""Provision ECOBOT's own upload key and an encrypted, verified recovery copy."""
import base64
import hashlib
import json
import os
from pathlib import Path
import secrets
import shutil
import sqlite3
import subprocess

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ROOT = Path(__file__).resolve().parent.parent
SCHOOL = ROOT.parent / 'schoolassistant'
config = json.loads((SCHOOL / 'installation.json').read_text())
data = (SCHOOL / config['data']).resolve()
keytool = Path(os.environ['JAVA_HOME']) / 'bin/keytool' if os.environ.get('JAVA_HOME') else Path(shutil.which('keytool') or 'keytool')
private = data / 'session/ecobot-signing'


def private_write(path, content):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, 'wb') as handle:
        handle.write(content)


def run(args, env=None):
    result = subprocess.run(args, env=env, capture_output=True, timeout=60)
    if result.returncode:
        raise SystemExit(f'{Path(args[0]).name}: operazione non riuscita; nessun segreto stampato')
    return result.stdout


os.umask(0o077)
private.mkdir(parents=True, exist_ok=True, mode=0o700)
private.chmod(0o700)
store = private / 'ecobot-upload.p12'
password_path = private / 'password.txt'
if store.exists() != password_path.exists():
    raise SystemExit('Provisioning incompleto: verificare i file privati senza rigenerare la chiave.')
if not store.exists():
    password = secrets.token_urlsafe(40)
    private_write(password_path, password.encode())
    run([str(keytool), '-genkeypair', '-keystore', str(store), '-storetype', 'PKCS12',
         '-alias', 'ecobot-upload', '-keyalg', 'RSA', '-keysize', '3072',
         '-sigalg', 'SHA256withRSA', '-validity', '10000',
         '-dname', 'CN=ECOBOT-3 Upload, OU=Android Upload',
         '-storepass:env', 'ECOBOT_UPLOAD_PASSWORD', '-keypass:env', 'ECOBOT_UPLOAD_PASSWORD'],
        env={**os.environ, 'ECOBOT_UPLOAD_PASSWORD': password})
password = password_path.read_text()
env = {**os.environ, 'ECOBOT_UPLOAD_PASSWORD': password}
certificate = run([str(keytool), '-exportcert', '-keystore', str(store),
                   '-alias', 'ecobot-upload', '-storepass:env', 'ECOBOT_UPLOAD_PASSWORD'], env)
fingerprint = hashlib.sha256(certificate).hexdigest().upper()
pem = run([str(keytool), '-exportcert', '-rfc', '-keystore', str(store),
           '-alias', 'ecobot-upload', '-storepass:env', 'ECOBOT_UPLOAD_PASSWORD'], env)
properties = (f'storeFile={store}\nstorePassword={password}\n'
              f'keyAlias=ecobot-upload\nkeyPassword={password}\n').encode()
for destination in [private / 'signing.properties', ROOT / 'android/signing.properties']:
    if destination.exists():
        if destination.read_bytes() != properties:
            raise SystemExit('Configurazione firma esistente diversa: nessuna sovrascrittura.')
    else:
        private_write(destination, properties)
    destination.chmod(0o600)
store.chmod(0o600)
password_path.chmod(0o600)
(ROOT / 'store/ecobot-upload-certificate.pem').write_bytes(pem)

# The installation recovery key is already included in SchoolAssistant's
# encrypted backups. Never display or persist it outside the keyring.
with sqlite3.connect((data / 'schoolassistant.sqlite').as_uri() + '?mode=ro', uri=True) as db:
    installation = json.loads(db.execute("SELECT value FROM settings WHERE key='installationId'").fetchone()[0])
recovery_key = run(['secret-tool', 'lookup', 'application', 'schoolassistant',
                    'installation', installation, 'key', 'argo-key']).strip()
if len(recovery_key) != 64:
    raise SystemExit('Chiave creata; sbloccare il portachiavi per completare la copia di recupero.')
payload = json.dumps({
    'schemaVersion': 1, 'packageName': 'it.ecobot.controller',
    'certificateSha256': fingerprint,
    'files': {name: base64.b64encode((private / name).read_bytes()).decode()
              for name in ['ecobot-upload.p12', 'password.txt', 'signing.properties']},
}, sort_keys=True).encode()
cipher = AESGCM(bytes.fromhex(recovery_key.decode()))
recovery = private / 'recovery.aesgcm'
aad = b'ECOBOT-3 upload key recovery v1'
if recovery.exists():
    encrypted = recovery.read_bytes()
    if cipher.decrypt(encrypted[:12], encrypted[12:], aad) != payload:
        raise SystemExit('Copia recupero esistente diversa: nessuna sovrascrittura.')
else:
    nonce = os.urandom(12)
    private_write(recovery, nonce + cipher.encrypt(nonce, payload, aad))
encrypted = recovery.read_bytes()
assert cipher.decrypt(encrypted[:12], encrypted[12:], aad) == payload
profile_path = ROOT / 'store/play-account.json'
profile = json.loads(profile_path.read_text())
profile['ecobot']['uploadCertificateSha256'] = fingerprint
profile_path.write_text(json.dumps(profile, indent=2, ensure_ascii=False) + '\n')
print(json.dumps({'certificateSha256': fingerprint, 'privateDirectory': str(private),
                  'encryptedRecoveryVerified': True,
                  'externalBackupOfNewKeyVerified': False}, indent=2))
