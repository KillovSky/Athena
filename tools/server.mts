// Terminal real da Iris com sessão simulada, o plugin dynamic-commands e um WhatsApp falso.
import { createServer } from 'node:http';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const irisDir = process.env.IRIS_DIR!;
const load = (path: string) => import(pathToFileURL(join(irisDir, path)).href);
const { TerminalPlugin } = await load('src/plugins/terminal/index.ts');

const calls: unknown[][] = [];
const handlers = new Map<string, ((event: unknown) => unknown)[]>();
const bus = {
  on(type: string, handler: (event: unknown) => unknown) {
    handlers.set(type, [...(handlers.get(type) ?? []), handler]);
    return { unsubscribe() {} };
  },
  async emit(event: { type: string }) {
    for (const handler of handlers.get(event.type) ?? []) await handler(event);
  },
};
const members = [{ id: '5511111111111@s.whatsapp.net', admin: 'admin' }, { id: '5511999999999@s.whatsapp.net', admin: null }];
const session = new Proxy({}, {
  get(_target, name: string) {
    if (name === 'then') return undefined;
    if (name === 'getGroupMetadata') return async () => ({ subject: 'Grupo', participants: members });
    return async (...args: unknown[]) => {
      if (name !== 'markAsRead') calls.push([name, ...args]);
      return 'MSG1';
    };
  },
});
const sql = { groups: { findById: async () => ({ prefix: '!' }) }, general: { query: async () => [] } };
const logger = { info() {}, warn() {}, error() {}, debug() {}, child() { return logger; } };
const context = {
  config: {
    httpPort: Number(process.env.PORT),
    httpsPort: Number(process.env.TLS_PORT),
    tlsKeyPath: join(process.env.TLS_DIR!, 'key.pem'),
    tlsCertPath: join(process.env.TLS_DIR!, 'cert.pem'),
    forceHttps: false,
    grantTtlMs: 3_600_000,
  },
  rawConfig: { get: (key: string) => ({ yourName: 'User', secretKey: 'senha-de-teste' })[key] },
  rootPath: irisDir,
  logger,
  eventBus: bus,
  services: {
    get: (name: string) => (name === 'iris/shell' ? { isAllowed: () => false } : {}),
    getOrNull: (name: string) => ({ 'iris/session': session, 'iris/sql': sql, 'iris/shell': { isAllowed: () => false } })[name] ?? null,
  },
};
const plugin = new TerminalPlugin();
await plugin.onInit(context);
await plugin.onStart(context);

// Porta auxiliar: POST injeta uma mensagem do WhatsApp; GET devolve o que foi pedido à sessão.
createServer(async (request, response) => {
  if (request.method === 'GET') {
    response.end(JSON.stringify(calls.splice(0)));
    return;
  }
  let raw = '';
  for await (const chunk of request) raw += chunk;
  const { body, sender = '5511999999999@s.whatsapp.net', fromMe = false, group = true } = JSON.parse(raw);
  const chat = group ? '123@g.us' : sender;
  await bus.emit({
    type: 'message:received',
    timestamp: Date.now(),
    message: {
      id: 'IN1',
      chat: { id: chat, isGroup: group, groupName: 'Grupo' },
      sender: { id: sender, displayName: 'Ana' },
      body,
      mediaType: 'text',
      timestamp: Date.now(),
      hasMedia: false,
      key: { remoteJid: chat, id: 'IN1', fromMe },
    },
  } as never);
  response.end('{}');
}).listen(Number(process.env.AUX_PORT));
