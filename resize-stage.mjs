import { readFile, writeFile } from 'node:fs/promises';
import { deflateSync, inflateSync } from 'node:zlib';

const original = process.argv.includes('--original');
const originalHud = process.argv.includes('--original-hud');
const source = new URL(originalHud ? './reference/original-with-hud.swf'
  : original ? './reference/game.swf' : './reference/vector-aircraft.swf', import.meta.url);
const output = new URL(originalHud ? './reference/TU-95-original-hud-960x540.swf'
  : original ? './reference/TU-95-original-960x540.swf' : './reference/TU-95-960x540.swf',
  import.meta.url);
const swf = await readFile(source);
if (swf.toString('ascii', 0, 3) !== 'CWS') throw new Error('Expected a compressed AVM1 SWF');
const movie = inflateSync(swf.subarray(8));
const rectSize = Math.ceil((5 + 4 * (movie[0] >>> 3)) / 8);
const swfRate = movie.subarray(rectSize, rectSize + 2);
const frameCount = movie.readUInt16LE(rectSize + 2);
const gameId = 2910;
const viewportId = 2950;
const logicalWidth = 670;
const logicalHeight = 450;
const width = 960;
const height = 540;

function u16(value) {
  const buffer = Buffer.alloc(2);
  buffer.writeUInt16LE(value);
  return buffer;
}

function u32(value) {
  const buffer = Buffer.alloc(4);
  buffer.writeUInt32LE(value);
  return buffer;
}

function tag(code, body = Buffer.alloc(0)) {
  const head = u16((code << 6) | Math.min(body.length, 63));
  return Buffer.concat(body.length < 63 ? [head, body] : [head, u32(body.length), body]);
}

function bits(fields) {
  let stream = '';
  for (const [value, size] of fields) {
    stream += (value & ((1 << size) - 1)).toString(2).padStart(size, '0');
  }
  const padded = stream.padEnd(Math.ceil(stream.length / 8) * 8, '0');
  return Buffer.from(padded.match(/.{8}/g).map(byte => parseInt(byte, 2)));
}

function action(opcode, body = Buffer.alloc(0)) {
  const prefix = Buffer.from([opcode]);
  return opcode < 0x80 ? prefix : Buffer.concat([prefix, u16(body.length), body]);
}

const text = value => Buffer.from(value + '\0', 'ascii');
const simple = (...codes) => Buffer.from(codes);
const push = (...values) => action(0x96, Buffer.concat(values.map(value => {
  if (typeof value === 'string') return Buffer.concat([simple(0), text(value)]);
  if (typeof value === 'boolean') return simple(5, Number(value));
  if (Number.isInteger(value)) return Buffer.concat([simple(7), u32(value)]);
  const number = Buffer.alloc(4);
  number.writeFloatLE(value);
  return Buffer.concat([simple(1), number]);
})));
const variable = name => Buffer.concat([push(name), simple(0x1c)]);
const member = (object, name) => Buffer.concat([object, push(name), simple(0x4e)]);

const scaleX = Math.round(width / logicalWidth * 65536);
const scaleY = Math.round(height / logicalHeight * 65536);
const transform = bits([[1, 1], [18, 5], [scaleX, 18], [scaleY, 18], [0, 1], [0, 5]]);
const clipInitialize = Buffer.concat([
  variable('this'), push('_lockroot', true), simple(0x4f, 0),
]);

function installArrowAliases() {
  const key = variable('Key');
  const receiver = variable('this');
  const nativePoll = 'tu95NativeIsDown';
  const aliasMap = 'tu95ArrowAliases';
  const poll = argument => Buffer.concat([
    argument, push(1), receiver, push(nativePoll), simple(0x52), // CallMethod
  ]);
  const returnTrue = Buffer.concat([push(true), simple(0x3e)]);
  const pollAlias = Buffer.concat([poll(variable('alias')), simple(0x3e)]);
  const handler = Buffer.concat([
    poll(variable('keyCode')), simple(0x12), // Try the real key first.
    action(0x9d, u16(returnTrue.length)), returnTrue,
    push('alias'), member(receiver, aliasMap), variable('keyCode'), simple(0x4e, 0x3c),
    variable('alias'), simple(0x12), action(0x9d, u16(pollAlias.length)), pollAlias,
    push(false), simple(0x3e, 0),
  ]);
  const functionHeader = Buffer.concat([text(''), u16(1), text('keyCode'), u16(handler.length)]);

  return Buffer.concat([
    key, push(nativePoll), member(key, 'isDown'), simple(0x4f),
    key, push(aliasMap, '37', 65, '38', 87, '39', 68, '40', 83, 4),
    simple(0x43, 0x4f), // InitObject, SetMember
    // Clear the native method's read-only flag before wrapping it.
    push(4, 0, 'isDown'), key, push(4, 'ASSetPropFlags'), simple(0x3d, 0x17),
    key, push('isDown'), action(0x9b, functionHeader), handler, simple(0x4f),
  ]);
}

function setupGame() {
  const original = 'nativeViewportHitTest';
  const prototype = member(variable('MovieClip'), 'prototype');
  const callHitTest = args => Buffer.concat([
    ...args, push(args.length), variable('this'), push(original), simple(0x52, 0x3e),
  ]);
  const clipQuery = callHitTest([variable('x')]);
  // Point queries use the outer movie's coordinates. Include the current
  // camera offset inside the fixed viewport scale.
  const scaled = (arg, offset, scale) => Buffer.concat([
    variable(arg), member(variable('_root'), offset), simple(0x0a), push(scale), simple(0x0c),
  ]);
  const pointQuery = callHitTest([
    variable('shape'), scaled('y', '_y', scaleY / 65536), scaled('x', '_x', scaleX / 65536),
  ]);
  const handler = Buffer.concat([
    member(variable('arguments'), 'length'), push(1), simple(0x49),
    action(0x9d, u16(pointQuery.length)), pointQuery, clipQuery, simple(0),
  ]);
  // AVM1 stores the function body after the action payload, which ends at CodeSize.
  const func = Buffer.concat([action(0x9b, Buffer.concat([
    text(''), u16(3), text('x'), text('y'), text('shape'), u16(handler.length),
  ])), handler]);
  // The outer movie has already loaded the library before this clip exists.
  return tag(12, Buffer.concat([
    clipInitialize.subarray(0, -1),
    prototype, push(original), member(prototype, 'hitTest'), simple(0x4f),
    prototype, push('hitTest'), func, simple(0x4f),
    ...(originalHud ? [installArrowAliases()] : []),
    action(0x81, u16(4)), simple(0x07, 0),
  ]));
}

const library = [];
const game = [u16(gameId), u16(frameCount), setupGame()];
const timelineCodes = new Set([0, 1, 4, 5, 12, 15, 18, 19, 26, 28, 43, 45, 70, 89]);
let frame = 1;
for (let offset = rectSize + 4; offset < movie.length;) {
  const start = offset;
  const header = movie.readUInt16LE(offset);
  const code = header >>> 6;
  let length = header & 63;
  offset += 2;
  if (length === 63) {
    length = movie.readUInt32LE(offset);
    offset += 4;
  }
  if (!timelineCodes.has(code) && length >= 2
      && ![9, 56, 69].includes(code) && [gameId, viewportId].includes(movie.readUInt16LE(offset))) {
    throw new Error('The wrapper character ID is already in use');
  }
  offset += length;
  if (timelineCodes.has(code)) {
    // Preserve frame numbering and labels without instantiating the old loader.
    if (frame >= 5 || code === 1 || code === 43) game.push(movie.subarray(start, offset));
    if (code === 1) frame++;
  } else {
    library.push(movie.subarray(start, offset));
  }
}

const placeGame = tag(26, Buffer.concat([simple(0x26), u16(1), u16(gameId), simple(0), text('game')]));
const viewport = tag(39, Buffer.concat([u16(viewportId), u16(1), placeGame, tag(1), tag(0)]));
const placeViewport = tag(26, Buffer.concat([simple(0x06), u16(1), u16(viewportId), transform]));
const stage = bits([[16, 5], [0, 16], [width * 20, 16], [0, 16], [height * 20, 16]]);
const body = Buffer.concat([
  stage, swfRate, u16(1), ...library, tag(39, Buffer.concat(game)), viewport, placeViewport,
  tag(12, simple(0x07, 0)), tag(1), tag(0),
]);
const header = Buffer.from(swf.subarray(0, 8));
header.writeUInt32LE(body.length + 8, 4);
await writeFile(output, Buffer.concat([header, deflateSync(body)]));
console.log(`Wrote ${width} × ${height} standalone SWF to ${output.pathname}`);
