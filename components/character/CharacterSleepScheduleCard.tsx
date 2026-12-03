import React from 'react';
import {
    DEFAULT_ROLE_SLEEP_SCHEDULE,
    normalizeRoleSleepSchedule,
    type RoleSleepSchedule,
} from '../../utils/roleSleepSchedule';

interface CharacterSleepScheduleCardProps {
    schedule?: RoleSleepSchedule;
    onChange: (schedule: RoleSleepSchedule) => void;
}

const CharacterSleepScheduleCard: React.FC<CharacterSleepScheduleCardProps> = ({ schedule, onChange }) => {
    const value = normalizeRoleSleepSchedule(schedule || DEFAULT_ROLE_SLEEP_SCHEDULE);
    const update = (patch: Partial<RoleSleepSchedule>) => onChange({ ...value, ...patch });
    const sameTime = value.startTime === value.endTime;

    return (
        <section className="rounded-3xl border border-indigo-50 bg-white p-4 shadow-sm">
            <div className="flex items-center justify-between gap-3">
                <div className="min-w-0">
                    <h3 className="text-sm font-semibold text-slate-700">角色夜间休息</h3>
                    <p className="mt-1 text-[11px] leading-relaxed text-slate-400">
                        单独设置这个角色的作息，不会修改你的睡眠监督或闹钟。
                    </p>
                </div>
                <button
                    type="button"
                    role="switch"
                    aria-checked={value.enabled}
                    onClick={() => update({ enabled: !value.enabled })}
                    className={`relative h-6 w-11 shrink-0 rounded-full p-1 transition-colors ${value.enabled ? 'bg-indigo-500' : 'bg-slate-200'}`}
                >
                    <span className={`block h-4 w-4 rounded-full bg-white shadow transition-transform ${value.enabled ? 'translate-x-5' : 'translate-x-0'}`} />
                </button>
            </div>
            {value.enabled && (
                <div className="mt-4 grid grid-cols-2 gap-3">
                    <label className="block min-w-0">
                        <span className="mb-1.5 block text-[11px] font-medium text-slate-500">入睡时间</span>
                        <input
                            type="time"
                            value={value.startTime}
                            onChange={event => update({ startTime: event.target.value })}
                            className="w-full rounded-xl border border-slate-100 bg-slate-50 px-3 py-2.5 text-sm text-slate-700 outline-none focus:border-indigo-200 focus:ring-2 focus:ring-indigo-100"
                        />
                    </label>
                    <label className="block min-w-0">
                        <span className="mb-1.5 block text-[11px] font-medium text-slate-500">起床时间</span>
                        <input
                            type="time"
                            value={value.endTime}
                            onChange={event => update({ endTime: event.target.value })}
                            className="w-full rounded-xl border border-slate-100 bg-slate-50 px-3 py-2.5 text-sm text-slate-700 outline-none focus:border-indigo-200 focus:ring-2 focus:ring-indigo-100"
                        />
                    </label>
                </div>
            )}
            {value.enabled && (
                <p className={`mt-3 text-[10px] leading-relaxed ${sameTime ? 'text-amber-500' : 'text-slate-400'}`}>
                    {sameTime
                        ? '入睡和起床时间相同，暂时不会形成有效休息时段。'
                        : '支持跨午夜时段。休息期间暂停主动感知和自主联系；你主动发起聊天时，角色仍可醒来回应。'}
                </p>
            )}
        </section>
    );
};

export default CharacterSleepScheduleCard;
