// Run by two-player.py; set NODE_PATH to the installed minecraft-protocol dependencies.
const mc = require('minecraft-protocol');
const assert = require('node:assert/strict');
const [port, version, integrations] = process.argv.slice(2);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const clients = [];
const protocol = require('minecraft-data')(version).protocol.play.toServer.types;
function move(client, point) {
  client.write('position_look', { ...point, yaw: 0, pitch: 0, onGround: true, flags: { onGround: true, hasHorizontalCollision: false } });
  if (protocol.packet_tick_end) client.write('tick_end', {});
}
async function until(test, label, timeout = 12000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) { if (test()) return; await sleep(50); }
  throw new Error(`Timed out: ${label}`);
}
function consoleCommand(command) { process.stdout.write(`CONSOLE ${command}\n`); }
function command(client, text) { client.chat(text); }
function connect(username) {
  const bot = process.env.ZENTPA_FULL_CLIENT ? require('mineflayer').createBot({ host: '127.0.0.1', port: Number(port), username, version, auth: 'offline', physicsEnabled: false, plugins: { physics: false } }) : null;
  const client = bot ? bot._client : mc.createClient({ host: '127.0.0.1', port: Number(port), username, version, auth: 'offline' });
  client.bot = bot;
  clients.push(client);
  client.messages = [];
  client.on('system_chat', packet => client.messages.push(JSON.stringify(packet)));
  client.on('position', packet => {
    client.position = { x: packet.x, y: packet.y, z: packet.z };
    client.write('teleport_confirm', { teleportId: packet.teleportId });
    if (!client.loaded && protocol.packet_player_loaded) { client.write('player_loaded', {}); client.loaded = true; }
    move(client, client.position);
  });
  client.on('update_health', packet => { client.food = packet.food; });
  client.on('error', error => { client.failure = error.message; });
  client.on('kick_disconnect', packet => { client.failure = JSON.stringify(packet); });
  return client;
}
async function expect(client, text, start = 0) {
  await until(() => client.messages.slice(start).some(message => message.includes(text)), `${client.username}: ${text}`);
}
async function main() {
  const a = connect('ZenTpaAlice'), b = connect('ZenTpaBob');
  await until(() => a.position && b.position, 'both players joined', 30000);
  consoleCommand('op ZenTpaAlice'); consoleCommand('op ZenTpaBob');
  consoleCommand('gamemode creative ZenTpaAlice'); consoleCommand('gamemode creative ZenTpaBob');
  await sleep(600);
  consoleCommand('tp ZenTpaAlice 0 65 0'); consoleCommand('tp ZenTpaBob 1024 65 1024');
  await until(() => Math.abs(a.position.x) < 1 && b.position.x > 1000, 'players in distant regions');
  if (integrations) { command(a, '/zentpaverify placeholders'); await expect(a, 'VERIFY placeholders: true|0|0|0'); }
  let start = a.messages.length;
  command(a, '/tpa ZenTpaBob');
  await expect(a, 'Request sent', start);
  await expect(b, 'run_command');
  command(b, '/tpaccept ZenTpaAlice');
  await expect(a, 'Teleported!', start);
  await until(() => a.position.x > 1000, 'TPA arrived in destination region');
  await until(() => a.food === 18, 'successful teleport charged hunger exactly once');
  if (integrations) { command(a, '/zentpaverify balance'); await expect(a, 'VERIFY balance: 95.0 withdrawals: 1'); }

  consoleCommand('tp ZenTpaAlice 0 65 0');
  await until(() => Math.abs(a.position.x) < 1, 'reset Alice');
  start = b.messages.length;
  command(a, '/tpahere ZenTpaBob');
  await sleep(300);
  command(b, '/tpaccept ZenTpaAlice');
  await expect(b, 'Teleported!', start);
  await until(() => Math.abs(b.position.x) < 1, 'TPAHERE arrived');

  start = a.messages.length;
  command(a, '/tpa ZenTpaBob'); await sleep(200); command(b, '/tpdeny ZenTpaAlice');
  await expect(a, 'denied your teleport request', start);
  start = a.messages.length;
  command(a, '/tpa ZenTpaBob'); await sleep(200); command(a, '/tpcancel');
  await expect(a, 'request has been cancelled', start);
  start = a.messages.length;
  command(a, '/tpa ZenTpaBob');
  await expect(a, 'has expired', start);

  command(b, '/tptoggle'); await sleep(200);
  start = a.messages.length;
  command(a, '/tpa ZenTpaBob'); await expect(a, 'not accepting teleport requests', start);
  command(b, '/tptoggle'); await sleep(200);

  start = a.messages.length;
  command(a, '/tpa ZenTpaBob'); await sleep(200); command(b, '/tpaccept ZenTpaAlice');
  await expect(a, 'Teleporting in', start);
  const point = a.position;
  if (integrations) command(a, '/zentpaverify position');
  move(a, { x: point.x + 2, y: point.y, z: point.z });
  await sleep(250);
  if (integrations) command(a, '/zentpaverify position');
  await expect(a, 'Teleport cancelled!', start);

  // Capture an independently loaded dimension from console, then teleport across worlds.
  consoleCommand('execute in minecraft:the_nether run tp ZenTpaBob 128 70 128');
  await sleep(1000);
  start = a.messages.length;
  command(a, '/tpa ZenTpaBob'); await sleep(200); command(b, '/tpaccept ZenTpaAlice');
  await expect(a, 'Teleported!', start);
  await until(() => Math.abs(a.position.x - 128) < 2, 'cross-world arrival');

  start = b.messages.length;
  command(a, '/tpa ZenTpaBob'); await sleep(200); a.end('disconnect test');
  await expect(b, 'request was cancelled', start);
  assert(!b.failure, b.failure);
  console.log('RESULT ' + JSON.stringify({ status: 'passed', scenarios: [
    'cross-region TPA', 'TPAHERE', 'hunger charge', 'clickable actions', 'deny', 'cancel',
    'expiry', 'toggle', 'movement cancellation', 'cross-world teleport', 'disconnect cleanup',
    ...(integrations ? ['PlaceholderAPI live values', 'Vault currency charge exactly once'] : [])
  ] }));
}
main().catch(error => { for (const client of clients) console.error(client.username, client.messages.slice(-5)); console.error(error.stack); console.log('RESULT ' + JSON.stringify({ status: 'failed', error: error.message })); process.exitCode = 1; })
  .finally(async () => { for (const client of clients) client.end('test complete'); await sleep(200); process.exit(process.exitCode || 0); });
