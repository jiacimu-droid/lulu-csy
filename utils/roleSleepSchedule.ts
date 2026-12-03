export interface RoleSleepSchedule {
    enabled: boolean;
    startTime: string;
    endTime: string;
}

export const DEFAULT_ROLE_SLEEP_SCHEDULE: RoleSleepSchedule = {
    enabled: false,
    startTime: '23:00',
    endTime: '07:00',
};

function parseMinutesOfDay(value?: string): number | null {
    if (!value || !/^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value)) return null;
    const [hours, minutes] = value.split(':').map(Number);
    return hours * 60 + minutes;
}

export function normalizeRoleSleepSchedule(
    schedule?: Partial<RoleSleepSchedule> | null,
): RoleSleepSchedule {
    return {
        enabled: schedule?.enabled === true,
        startTime: parseMinutesOfDay(schedule?.startTime) === null
            ? DEFAULT_ROLE_SLEEP_SCHEDULE.startTime
            : schedule!.startTime!,
        endTime: parseMinutesOfDay(schedule?.endTime) === null
            ? DEFAULT_ROLE_SLEEP_SCHEDULE.endTime
            : schedule!.endTime!,
    };
}

/** True only within the configured interval; start=end is treated as no interval. */
export function isRoleSleepWindowActive(
    schedule?: Partial<RoleSleepSchedule> | null,
    at: number = Date.now(),
): boolean {
    if (!schedule?.enabled || !Number.isFinite(at)) return false;
    const start = parseMinutesOfDay(schedule.startTime);
    const end = parseMinutesOfDay(schedule.endTime);
    if (start === null || end === null || start === end) return false;

    const now = new Date(at);
    const minute = now.getHours() * 60 + now.getMinutes();
    return start < end
        ? minute >= start && minute < end
        : minute >= start || minute < end;
}

/** Delay to the next start/end boundary in the device's local timezone. */
export function getNextRoleSleepBoundaryDelayMs(
    schedule?: Partial<RoleSleepSchedule> | null,
    nowMs: number = Date.now(),
): number | null {
    if (!schedule?.enabled || !Number.isFinite(nowMs)) return null;
    const start = parseMinutesOfDay(schedule.startTime);
    const end = parseMinutesOfDay(schedule.endTime);
    if (start === null || end === null || start === end) return null;

    const candidates = [start, end].map(minutes => {
        const boundary = new Date(nowMs);
        boundary.setHours(Math.floor(minutes / 60), minutes % 60, 0, 0);
        if (boundary.getTime() <= nowMs) boundary.setDate(boundary.getDate() + 1);
        return boundary.getTime();
    });
    return Math.max(0, Math.min(...candidates) - nowMs);
}
