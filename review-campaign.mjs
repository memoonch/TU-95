import { readFile, writeFile } from 'node:fs/promises';
import { deflateSync, inflateSync } from 'node:zlib';

const originalHud = process.argv.includes('--original-hud');
const source = await readFile(new URL(originalHud ? './reference/TU-95-original-hud-960x540.swf'
  : './reference/vector-aircraft.swf', import.meta.url));
if (source.toString('ascii', 0, 3) !== 'CWS') throw new Error('Expected a compressed game SWF');
const body = inflateSync(source.subarray(8));
const stageEnd = Math.ceil((5 + 4 * (body[0] >> 3)) / 8) + 4;
let timeline = body;
let timelineStart = stageEnd;
let gameTag;
if (originalHud) {
  for (let offset = stageEnd; offset < body.length;) {
    const start = offset;
    const header = body.readUInt16LE(offset);
    offset += 2;
    let length = header & 63;
    if (length === 63) {
      length = body.readUInt32LE(offset);
      offset += 4;
    }
    if ((header >>> 6) === 39 && body.readUInt16LE(offset) === 2910) {
      gameTag = { start, end: offset + length };
      timeline = body.subarray(offset, gameTag.end);
      timelineStart = 4;
      break;
    }
    offset += length;
  }
  if (!gameTag) throw new Error('Missing the game timeline');
}
let titleShowFrame = timelineStart;
let frame = 1;
while (titleShowFrame < timeline.length) {
  const header = timeline.readUInt16LE(titleShowFrame);
  if ((header >>> 6) === 1 && frame++ === 5) break;
  const length = header & 63;
  titleShowFrame += length === 63
    ? 6 + timeline.readUInt32LE(titleShowFrame + 2) : 2 + length;
}
if (titleShowFrame >= timeline.length) throw new Error('Missing title frame');

// Enter the ending once, after the normal preloader finishes. Leave subsequent
// visits to the title alone so the ending's Main Menu action can be tested.
const flag = Buffer.from('\0campaignReviewVisited\0', 'ascii');
const push = payload => Buffer.concat([Buffer.from([0x96, payload.length, 0]), payload]);
const enterEnding = Buffer.concat([
  push(Buffer.concat([flag, Buffer.from([5, 1])])), Buffer.from([0x1d]),
  Buffer.from([0x81, 2, 0, 30, 0, 0x07]),
]);
const actions = Buffer.concat([
  push(flag), Buffer.from([0x1c, 0x9d, 2, 0, enterEnding.length, 0]),
  enterEnding, Buffer.from([0]),
]);
const actionHeader = Buffer.alloc(6);
actionHeader.writeUInt16LE((12 << 6) | 63);
actionHeader.writeUInt32LE(actions.length, 2);
const endingTimeline = Buffer.concat([
  timeline.subarray(0, titleShowFrame), actionHeader, actions, timeline.subarray(titleShowFrame),
]);
let review = endingTimeline;
if (gameTag) {
  const spriteHeader = Buffer.alloc(6);
  spriteHeader.writeUInt16LE((39 << 6) | 63);
  spriteHeader.writeUInt32LE(endingTimeline.length, 2);
  review = Buffer.concat([
    body.subarray(0, gameTag.start), spriteHeader, endingTimeline, body.subarray(gameTag.end),
  ]);
}
const header = Buffer.from(source.subarray(0, 8));
header.writeUInt32LE(review.length + 8, 4);
await writeFile(new URL('./reference/campaign-review.swf', import.meta.url),
  Buffer.concat([header, deflateSync(review)]));
