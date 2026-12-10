import { Injectable } from '@angular/core';
import { Capacitor, registerPlugin } from '@capacitor/core';

interface AlarmStatus {
  time: number;
  version: number;
  canExact: boolean;
  notificationsOn: boolean;
}

interface AlarmResult {
  result: string;
}

interface LeoAlarmPlugin {
  getStatus(): Promise<AlarmStatus>;

  setAlarm(options: {
    time: number;
    version: number;
    mode: 'alarmClock';
  }): Promise<AlarmResult>;

  cancelAlarm(options: {
    version: number;
  }): Promise<AlarmResult>;

  openExactAlarmSettings(): Promise<void>;
  requestNotifications(): Promise<void>;
}

const LeoAlarm = registerPlugin<LeoAlarmPlugin>('LeoAlarm');

@Injectable({ providedIn: 'root' })
export class LeaveByAlarm {
  async sync(leaveAt: string | null): Promise<string | null> {
    if (!Capacitor.isNativePlatform()) return null;

    const status = await LeoAlarm.getStatus();
    const time = leaveAt ? Date.parse(leaveAt) : 0;

    if (time === status.time) return 'unchanged';

    const version = status.version + 1;

    const result = time === 0
      ? await LeoAlarm.cancelAlarm({ version })
      : await LeoAlarm.setAlarm({
        time,
        version,
        mode: 'alarmClock',
      });

    return result.result;
  }
}
