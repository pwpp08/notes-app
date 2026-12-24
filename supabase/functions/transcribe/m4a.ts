/** Bytes a second at twice the bitrate the app records with. */
const DENSE = 12_000;

/**
 * How many seconds of sound there are in an m4a file, or null when it is something else. Read
 * from the file, because what the app says cannot be relied on. The file could be made to lie
 * as well, so a large one never counts as short.
 */
export function secondsOf(sound: Uint8Array): number | null {
  const view = new DataView(sound.buffer, sound.byteOffset, sound.byteLength);
  const name = (at: number) => String.fromCharCode(...sound.subarray(at, at + 4));
  if (sound.length < 16 || name(4) !== "ftyp") return null;

  /** The insides of the boxes called [wanted] between two places. */
  function* boxes(wanted: string, from: number, to: number): Generator<[number, number]> {
    for (let at = from; at + 8 <= to; ) {
      let size = view.getUint32(at);
      let head = 8;
      if (size === 1 && at + 16 <= to) {
        size = Number(view.getBigUint64(at + 8));
        head = 16;
      } else if (size === 0) size = to - at;
      if (size < head || at + size > to) return;
      if (name(at + 4) === wanted) yield [at + head, at + size];
      at += size;
    }
  }

  let longest = 0;
  for (const [a, b] of boxes("moov", 0, sound.length)) {
    for (const [c, d] of boxes("trak", a, b)) {
      for (const [e, f] of boxes("mdia", c, d)) {
        for (const [at, end] of boxes("mdhd", e, f)) {
          const long = sound[at] === 1;
          if (end - at < (long ? 32 : 20)) return null;
          const scale = view.getUint32(at + (long ? 20 : 12));
          const length = long ? Number(view.getBigUint64(at + 24)) : view.getUint32(at + 16);
          if (scale) longest = Math.max(longest, length / scale);
        }
      }
    }
  }
  return longest > 0 ? Math.max(longest, sound.length / DENSE) : null;
}
