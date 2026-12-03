import { describe, expect, it } from 'vitest';
import { formatDuration, getElapsedCallSeconds } from '../apps/voicecall/utils';

describe('voice call elapsed duration', () => {
    it('calculates elapsed seconds from timestamps rather than timer ticks', () => {
        expect(getElapsedCallSeconds(1_000, 241_999)).toBe(240);
    });

    it('does not produce negative duration when timestamps are reversed', () => {
        expect(getElapsedCallSeconds(10_000, 5_000)).toBe(0);
    });

    it('keeps MM:SS for calls under an hour', () => {
        expect(formatDuration(4 * 60 + 9)).toBe('04:09');
    });

    it('shows hours for longer calls without wrapping back to minutes', () => {
        expect(formatDuration(3_661)).toBe('01:01:01');
    });
});
