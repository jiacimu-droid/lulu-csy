import { describe, expect, it } from 'vitest';
import {
    getNextRoleSleepBoundaryDelayMs,
    isRoleSleepWindowActive,
} from '../utils/roleSleepSchedule';

const localDate = (hours: number, minutes = 0) => new Date(2026, 0, 15, hours, minutes, 0, 0).getTime();
const schedule = { enabled: true, startTime: '23:00', endTime: '07:00' };

describe('per-character sleep schedule', () => {
    it('supports a sleep window that crosses midnight', () => {
        expect(isRoleSleepWindowActive(schedule, localDate(23, 30))).toBe(true);
        expect(isRoleSleepWindowActive(schedule, localDate(3, 0))).toBe(true);
        expect(isRoleSleepWindowActive(schedule, localDate(7, 0))).toBe(false);
        expect(isRoleSleepWindowActive(schedule, localDate(12, 0))).toBe(false);
    });

    it('does not apply a disabled or invalid schedule', () => {
        expect(isRoleSleepWindowActive({ ...schedule, enabled: false }, localDate(23, 30))).toBe(false);
        expect(isRoleSleepWindowActive({ ...schedule, startTime: '25:00' }, localDate(23, 30))).toBe(false);
    });

    it('treats identical start and end times as no scheduled sleep window', () => {
        const allDay = { enabled: true, startTime: '23:00', endTime: '23:00' };
        expect(isRoleSleepWindowActive(allDay, localDate(23, 30))).toBe(false);
        expect(getNextRoleSleepBoundaryDelayMs(allDay, localDate(12, 0))).toBeNull();
    });

    it('returns the next local boundary for scheduling transitions', () => {
        expect(getNextRoleSleepBoundaryDelayMs(schedule, localDate(22, 30))).toBe(30 * 60 * 1000);
        expect(getNextRoleSleepBoundaryDelayMs(schedule, localDate(3, 0))).toBe(4 * 60 * 60 * 1000);
    });
});
