// Confirma que a própria Iris aceita e executa o arquivo gravado pelo app.
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const module = await import(pathToFileURL(join(process.env.IRIS_DIR!, 'src/plugins/dynamic-commands/index.ts')).href);
const plugin = new module.DynamicCommandsPlugin();
const logger = { info() {}, warn: (...args: unknown[]) => console.log('aviso', ...args), error() {}, debug() {} };
await plugin.onInit({
  rootPath: process.env.IRIS_DIR,
  rawConfig: { get: (key: string) => (key === 'dynamicCommands.path' ? process.argv[2] : undefined) },
  logger,
  services: { register() {}, getOrNull: () => null },
});
await plugin.reload();
let answer = '';
const outcome = await plugin.execute('ola', {
  message: { sender: '55@s.whatsapp.net', pushName: 'Ana', groupId: undefined, text: '', args: [], prefix: '!', command: 'ola' },
  isAdmin: false, isGroup: false, logger,
  reply: async (text: string) => { answer = text; },
  sendMedia: async () => {},
});
const ok = outcome === 'executed' && answer.startsWith('Olá, Ana!');
console.log(`${ok ? 'ok    ' : 'FALHOU'} a Iris carrega e executa o comando criado`);
process.exit(ok ? 0 : 1);
