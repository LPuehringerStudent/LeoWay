import { inject, Injectable, InjectionToken } from '@angular/core';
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

export interface LeoAlarmPlugin {
  getStatus(): Promise<AlarmStatus>;

  setAlarm(options: { time: number; version: number; mode: 'alarmClock' }): Promise<AlarmResult>;

  cancelAlarm(options: { version: number }): Promise<AlarmResult>;

  openExactAlarmSettings(): Promise<void>;
  requestNotifications(): Promise<void>;
}

/** Native alarm plugin (Android). A token, so unit tests can swap it without mocking `@capacitor/core`. */
export const LEO_ALARM = new InjectionToken<LeoAlarmPlugin>('LeoAlarm', {
  providedIn: 'root',
  factory: () => {
    // registerPlugin returns a Proxy that turns any property into a native call. Angular's injector probes values
    // for ngOnDestroy, which would call the plugin, so only these methods are exposed.
    const plugin = registerPlugin<LeoAlarmPlugin>('LeoAlarm');
    return {
      getStatus: () => plugin.getStatus(),
      setAlarm: (options) => plugin.setAlarm(options),
      cancelAlarm: (options) => plugin.cancelAlarm(options),
      openExactAlarmSettings: () => plugin.openExactAlarmSettings(),
      requestNotifications: () => plugin.requestNotifications(),
    };
  },
});

/** True inside the Capacitor app, false in the browser. */
export const IS_NATIVE_PLATFORM = new InjectionToken<() => boolean>('IsNativePlatform', {
  providedIn: 'root',
  factory: () => () => Capacitor.isNativePlatform(),
});

@Injectable({ providedIn: 'root' })
export class LeaveByAlarm {
  private readonly plugin = inject(LEO_ALARM);
  private readonly isNative = inject(IS_NATIVE_PLATFORM);

  private pendingSync: Promise<string | null> = Promise.resolve(null);

  sync(leaveAt: string | null): Promise<string | null> {
    const next = this.pendingSync.then(() => this.syncInternal(leaveAt));

    this.pendingSync = next.catch(() => null);

    return next;
  }

  private async syncInternal(leaveAt: string | null): Promise<string | null> {
    if (!this.isNative()) {
      return null;
    }

    const status = await this.plugin.getStatus();

    const parsedTime = leaveAt ? Date.parse(leaveAt) : 0;
    const time = Number.isFinite(parsedTime) && parsedTime > Date.now() ? parsedTime : 0;

    if (time === status.time) {
      return time > 0 && !status.notificationsOn ? 'notificationsDisabled' : 'unchanged';
    }

    const version = status.version + 1;

    const result =
      time === 0
        ? await this.plugin.cancelAlarm({ version })
        : await this.plugin.setAlarm({
            time,
            version,
            mode: 'alarmClock',
          });

    // Keep the alarm armed even without POST_NOTIFICATIONS; Android decides whether it can show the fallback.
    if (time > 0 && !status.notificationsOn) {
      return 'notificationsDisabled';
    }

    return result.result;
  }

  requestNotifications(): Promise<void> {
    return this.plugin.requestNotifications();
  }

  openExactAlarmSettings(): Promise<void> {
    return this.plugin.openExactAlarmSettings();
  }
}
