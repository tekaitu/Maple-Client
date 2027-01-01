import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';

const [binaryPath, runtimePath] = process.argv.slice(2);
if (!binaryPath || !runtimePath || process.argv.length !== 4) {
  console.error('Usage: node scripts/verify-embedded-maple-ui-runtime.mjs <launcher.exe> <maple_ui_ffi.dll>');
  process.exit(2);
}

const binary = readFileSync(binaryPath);
const runtime = readFileSync(runtimePath);
if (runtime.length === 0 || binary.indexOf(runtime) < 0) {
  console.error(`The launcher payload does not contain the runtime bytes from ${runtimePath}.`);
  process.exit(1);
}

const digest = createHash('sha256').update(runtime).digest('hex');
console.log(`Verified ${runtime.length} Maple-UI runtime bytes in ${binaryPath} (SHA-256 ${digest}).`);
