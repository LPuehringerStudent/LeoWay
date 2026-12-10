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

  setAlarm(options: { time: number; version: number; mode: 'alarmClock' }): Promise<AlarmResult>;

  cancelAlarm(options: { version: number }): Promise<AlarmResult>;

  openExactAlarmSettings(): Promise<void>;
  requestNotifications(): Promise<void>;
}

const LeoAlarm = registerPlugin<LeoAlarmPlugin>('LeoAlarm');

@Injectable({ providedIn: 'root' })
export class LeaveByAlarm {
  private pendingSync: Promise<string | null> = Promise.resolve(null);

  sync(leaveAt: string | null): Promise<string | null> {
    const next = this.pendingSync.then(() => this.syncInternal(leaveAt));

    this.pendingSync = next.catch(() => null);

    return next;
  }

  private async syncInternal(leaveAt: string | null): Promise<string | null> {
    if (!Capacitor.isNativePlatform()) return null;

    const status = await LeoAlarm.getStatus();

    const parsedTime = leaveAt ? Date.parse(leaveAt) : 0;
    const time = Number.isFinite(parsedTime) && parsedTime > Date.now() ? parsedTime : 0;

    if (time === status.time) {
      return time > 0 && !status.notificationsOn ? 'notificationsDisabled' : 'unchanged';
    }

    const version = status.version + 1;

    const result =
      time === 0
        ? await LeoAlarm.cancelAlarm({ version })
        : await LeoAlarm.setAlarm({
            time,
            version,
            mode: 'alarmClock',
          });

    // Keep the alarm armed even without POST_NOTIFICATIONS; Android decides whether it can show the fallback.
    if (time > 0 && !status.notificationsOn) return 'notificationsDisabled';

    return result.result;
  }

  requestNotifications(): Promise<void> {
    return LeoAlarm.requestNotifications();
  }

  openExactAlarmSettings(): Promise<void> {
    return LeoAlarm.openExactAlarmSettings();
  }
}
