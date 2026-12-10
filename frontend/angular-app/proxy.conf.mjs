// Dev server proxy (npm start): /api goes to the running platform. The target comes from
// FRONTEND_DEV_API_TARGET, in the environment or in the repository's .env (never hard-coded).
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

function fromEnvFile(name) {
  try {
    const text = readFileSync(fileURLToPath(new URL('../../.env', import.meta.url)), 'utf8');
    const line = text.split('\n').find((l) => l.startsWith(`${name}=`));
    return line?.slice(name.length + 1).trim();
  } catch {
    return undefined;
  }
}

const target = process.env.FRONTEND_DEV_API_TARGET || fromEnvFile('FRONTEND_DEV_API_TARGET');
if (!target) {
  throw new Error('Set FRONTEND_DEV_API_TARGET (e.g. in the repository .env) to the platform URL, such as Nginx.');
}

export default {
  '/api': { target, secure: false, changeOrigin: true },
};
