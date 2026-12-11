import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { IS_NATIVE_PLATFORM, LEO_ALARM, LeaveByAlarm } from './leave-by-alarm';

const mocks = {
  isNativePlatform: vi.fn(),
  getStatus: vi.fn(),
  setAlarm: vi.fn(),
  cancelAlarm: vi.fn(),
  openExactAlarmSettings: vi.fn(),
  requestNotifications: vi.fn(),
};

describe('LeaveByAlarm', () => {
  let service: LeaveByAlarm;

  beforeEach(() => {
    vi.clearAllMocks();

    TestBed.configureTestingModule({
      providers: [
        { provide: IS_NATIVE_PLATFORM, useValue: () => mocks.isNativePlatform() },
        {
          provide: LEO_ALARM,
          useValue: {
            getStatus: mocks.getStatus,
            setAlarm: mocks.setAlarm,
            cancelAlarm: mocks.cancelAlarm,
            openExactAlarmSettings: mocks.openExactAlarmSettings,
            requestNotifications: mocks.requestNotifications,
          },
        },
      ],
    });
    service = TestBed.inject(LeaveByAlarm);

    mocks.isNativePlatform.mockReturnValue(true);

    mocks.getStatus.mockResolvedValue({
      time: 0,
      version: 1,
      canExact: true,
      notificationsOn: true,
    });

    mocks.setAlarm.mockResolvedValue({ result: 'scheduled' });
    mocks.cancelAlarm.mockResolvedValue({ result: 'cancelled' });
  });

  it('does nothing on web platforms', async () => {
    mocks.isNativePlatform.mockReturnValue(false);

    expect(await service.sync(null)).toBeNull();
    expect(mocks.getStatus).not.toHaveBeenCalled();
  });

  it('does nothing when the alarm time is unchanged', async () => {
    const leaveAt = new Date(Date.now() + 60_000).toISOString();
    const time = Date.parse(leaveAt);

    mocks.getStatus.mockResolvedValue({
      time,
      version: 2,
      canExact: true,
      notificationsOn: true,
    });

    expect(await service.sync(leaveAt)).toBe('unchanged');
    expect(mocks.setAlarm).not.toHaveBeenCalled();
    expect(mocks.cancelAlarm).not.toHaveBeenCalled();
  });

  it('schedules a new alarm when the time changes', async () => {
    const leaveAt = new Date(Date.now() + 60_000).toISOString();
    const time = Date.parse(leaveAt);

    expect(await service.sync(leaveAt)).toBe('scheduled');

    expect(mocks.setAlarm).toHaveBeenCalledWith({
      time,
      version: 2,
      mode: 'alarmClock',
    });
  });

  it('cancels the alarm when leaveAt is null', async () => {
    mocks.getStatus.mockResolvedValue({
      time: Date.now() + 60_000,
      version: 2,
      canExact: true,
      notificationsOn: true,
    });

    expect(await service.sync(null)).toBe('cancelled');

    expect(mocks.cancelAlarm).toHaveBeenCalledWith({
      version: 3,
    });
  });

  it('cancels the alarm when leaveAt is in the past', async () => {
    mocks.getStatus.mockResolvedValue({
      time: Date.now() + 60_000,
      version: 2,
      canExact: true,
      notificationsOn: true,
    });

    expect(await service.sync(new Date(1).toISOString())).toBe('cancelled');

    expect(mocks.cancelAlarm).toHaveBeenCalledWith({
      version: 3,
    });
  });

  it('reschedules when the leave-by time changes', async () => {
    const oldTime = Date.now() + 60_000;
    mocks.getStatus.mockResolvedValue({
      time: oldTime,
      version: 4,
      canExact: true,
      notificationsOn: true,
    });
    const nextTime = Date.now() + 120_000;

    await service.sync(new Date(nextTime).toISOString());

    expect(mocks.setAlarm).toHaveBeenCalledWith({
      time: expect.any(Number),
      version: 5,
      mode: 'alarmClock',
    });
    expect(mocks.cancelAlarm).not.toHaveBeenCalled();
  });

  it('serializes overlapping syncs so each uses a fresh version', async () => {
    let status = { time: 0, version: 3, canExact: true, notificationsOn: true };
    mocks.getStatus.mockImplementation(async () => status);
    mocks.setAlarm.mockImplementation(async ({ time, version }) => {
      status = { ...status, time, version };
      return { result: 'scheduled' };
    });

    const first = service.sync(new Date(Date.now() + 60_000).toISOString());
    const second = service.sync(new Date(Date.now() + 120_000).toISOString());
    await Promise.all([first, second]);

    expect(mocks.setAlarm).toHaveBeenNthCalledWith(1, {
      time: expect.any(Number),
      version: 4,
      mode: 'alarmClock',
    });
    expect(mocks.setAlarm).toHaveBeenNthCalledWith(2, {
      time: expect.any(Number),
      version: 5,
      mode: 'alarmClock',
    });
  });

  it('explains that notifications must be enabled for an alert', async () => {
    mocks.getStatus.mockResolvedValue({
      time: 0,
      version: 1,
      canExact: false,
      notificationsOn: false,
    });

    expect(await service.sync(new Date(Date.now() + 60_000).toISOString())).toBe(
      'notificationsDisabled',
    );
    expect(mocks.setAlarm).toHaveBeenCalled();
  });
});
