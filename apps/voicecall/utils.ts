/** 共享工具函数 — voicecall 模块内部使用 */

/** 按真实接通时间差计算秒数，不依赖 setInterval 是否准时触发。 */
export const getElapsedCallSeconds = (startedAtMs: number, nowMs: number = Date.now()): number => {
    if (!Number.isFinite(startedAtMs) || !Number.isFinite(nowMs)) return 0;
    return Math.max(0, Math.floor((nowMs - startedAtMs) / 1000));
};

/** 格式化通话时长：不足一小时显示 MM:SS，满一小时显示 HH:MM:SS。 */
export const formatDuration = (seconds: number): string => {
    const safeSeconds = Math.max(0, Math.floor(Number.isFinite(seconds) ? seconds : 0));
    const hours = Math.floor(safeSeconds / 3600);
    const minutes = Math.floor((safeSeconds % 3600) / 60);
    const remainder = safeSeconds % 60;
    const mm = minutes.toString().padStart(2, '0');
    const ss = remainder.toString().padStart(2, '0');
    return hours > 0 ? `${hours.toString().padStart(2, '0')}:${mm}:${ss}` : `${mm}:${ss}`;
};