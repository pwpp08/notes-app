const RATES = [96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350];

/**
 * How many seconds of sound there are in plain AAC frames (ADTS), or null when it is something
 * else. Read from the frames themselves, because what the app says cannot be relied on.
 */
export function secondsOf(sound: Uint8Array): number | null {
  let at = 0;
  let seconds = 0;
  while (at + 7 <= sound.length) {
    if (sound[at] !== 0xff || (sound[at + 1] & 0xf6) !== 0xf0) return null;
    const rate = RATES[(sound[at + 2] >> 2) & 0xf];
    const size = ((sound[at + 3] & 3) << 11) | (sound[at + 4] << 3) | (sound[at + 5] >> 5);
    if (!rate || size <= 7) return null;
    // A frame can hold up to four blocks of 1024 samples.
    seconds += (((sound[at + 6] & 3) + 1) * 1024) / rate;
    at += size;
  }
  return at === sound.length && seconds > 0 ? seconds : null;
}
