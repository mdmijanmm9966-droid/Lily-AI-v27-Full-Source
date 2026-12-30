'use strict';
const http = require('node:http');
const crypto = require('node:crypto');
const WebSocket = require('ws');

const PORT = Number(process.env.PORT || 8080);
const rawTokens = process.env.LILY_TOKENS || '';
if (!rawTokens.trim()) {
  console.error('Set LILY_TOKENS=userId:longRandomToken,user2:anotherToken before starting.');
  process.exit(1);
}
const tokens = new Map(rawTokens.split(',').map(pair => pair.trim()).filter(Boolean).map(pair => {
  const i = pair.indexOf(':');
  if (i < 1) throw new Error('Invalid LILY_TOKENS entry');
  return [pair.slice(0, i), pair.slice(i + 1)];
}));
const peers = new Map();                 // userId -> websocket
const rooms = new Map();                 // roomId -> Set<userId>
const userRooms = new Map();             // userId -> Set<roomId>
const server = http.createServer((_req, res) => { res.writeHead(200, { 'content-type': 'text/plain' }); res.end('Lily Friend Circle signaling server'); });
const wss = new WebSocket.Server({ server, maxPayload: 64 * 1024, perMessageDeflate: false });

function send(ws, obj) { if (ws && ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(obj)); }
function relay(userId, obj) { send(peers.get(userId), obj); }
function cleanId(value, max = 80) { return typeof value === 'string' ? value.trim().slice(0, max) : ''; }
function leaveAll(userId) {
  for (const roomId of userRooms.get(userId) || []) {
    const members = rooms.get(roomId);
    if (!members) continue;
    members.delete(userId);
    for (const member of members) relay(member, { type: 'group_member_left', from: userId, room: roomId });
    if (!members.size) rooms.delete(roomId);
  }
  userRooms.delete(userId);
}

wss.on('connection', (ws, req) => {
  const userId = cleanId(req.headers['x-lily-user']);
  const auth = String(req.headers.authorization || '').replace(/^Bearer\s+/i, '');
  const expected = tokens.get(userId);
  if (!userId || !expected || Buffer.byteLength(auth) !== Buffer.byteLength(expected) || !crypto.timingSafeEqual(Buffer.from(auth), Buffer.from(expected))) {
    ws.close(1008, 'authentication failed'); return;
  }
  const old = peers.get(userId);
  if (old && old !== ws) old.close(4001, 'replaced by a newer connection');
  peers.set(userId, ws);
  send(ws, { type: 'connected', userId });
  for (const [otherId, otherWs] of peers) if (otherId !== userId) send(otherWs, { type: 'presence_update', userId, online: true });

  ws.on('message', buffer => {
    let msg;
    try { msg = JSON.parse(buffer.toString()); } catch { send(ws, { type: 'error', message: 'invalid JSON' }); return; }
    const type = cleanId(msg.type, 32);
    if (type === 'presence') {
      send(ws, { type: 'presence', online: true, userId });
      return;
    }
    if (type === 'online_list') {
      send(ws, { type: 'online_users', users: [...peers.keys()].filter(id => id !== userId) });
      return;
    }
    if (type === 'private_invite' || type === 'offer' || type === 'answer' || type === 'ice' || type === 'hangup') {
      const to = cleanId(msg.to);
      if (!to || to === userId) return;
      relay(to, { ...msg, from: userId, to });
      return;
    }
    if (type === 'join_group') {
      const roomId = cleanId(msg.room, 100);
      if (!roomId) return;
      if (!rooms.has(roomId)) rooms.set(roomId, new Set());
      const members = rooms.get(roomId);
      members.add(userId);
      if (!userRooms.has(userId)) userRooms.set(userId, new Set());
      userRooms.get(userId).add(roomId);
      const list = [...members];
      for (const member of members) relay(member, { type: 'group_participants', room: roomId, members: list });
      return;
    }
    if (type === 'leave_group') {
      const roomId = cleanId(msg.room, 100);
      const members = rooms.get(roomId);
      if (members) {
        members.delete(userId);
        for (const member of members) relay(member, { type: 'group_member_left', from: userId, room: roomId });
        if (!members.size) rooms.delete(roomId);
      }
      userRooms.get(userId)?.delete(roomId);
      return;
    }
    send(ws, { type: 'error', message: 'unsupported message type' });
  });

  ws.on('close', () => {
    if (peers.get(userId) === ws) {
      peers.delete(userId);
      leaveAll(userId);
      for (const otherWs of peers.values()) send(otherWs, { type: 'presence_update', userId, online: false });
    }
  });
  ws.on('error', () => {});
});

server.listen(PORT, '0.0.0.0', () => console.log(`Lily Friend Circle signaling listening on ${PORT}`));
