import { DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ConnectionStatsApi, StatsFilter, StatsReport } from '../core/connection-stats-api';

@Component({
  selector: 'app-statistics-page',
  imports: [DecimalPipe, NgTemplateOutlet, RouterLink],
  templateUrl: './statistics-page.html',
  styleUrl: './statistics-page.css',
})
export class StatisticsPage implements OnInit {
  protected readonly api = inject(ConnectionStatsApi);
  protected readonly report = signal<StatsReport | null>(null);
  protected readonly loading = signal(true);
  protected readonly needsLogin = signal(false);
  protected readonly error = signal('');
  protected readonly days = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
  private requested?: StatsFilter;

  ngOnInit() {
    void this.load();
  }

  protected retry() {
    void this.load(this.requested);
  }

  protected async load(filter?: StatsFilter) {
    this.requested = filter;
    this.loading.set(true);
    this.error.set('');
    try {
      this.report.set(await firstValueFrom(this.api.list(filter)));
    } catch (e) {
      const status = e instanceof HttpErrorResponse ? e.status : 0;
      if (status === 401 || status === 403) {
        this.report.set(null);
        this.needsLogin.set(true);
      } else {
        this.error.set(status === 400 ? 'Choose a period of 1 to 366 days.' : 'Statistics could not be loaded.');
      }
    } finally {
      this.loading.set(false);
    }
  }

  protected stopName(report: StatsReport, id: string) {
    return report.stops.find(stop => stop.id === id)?.name ?? id;
  }
}
