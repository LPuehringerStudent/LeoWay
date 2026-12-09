import { Routes } from '@angular/router';
import { HomePage } from './home/home-page';
import { PlaceholderPage } from './pages/placeholder-page';
import { ConnectPage } from './connect/connect-page';
import { PrivacyPage } from './privacy/privacy-page';
import { RoutePage } from './route/route-page';
import { AdminFeedsPage } from './admin/feeds/admin-feeds-page';
import { LatenessPage } from './lateness/lateness-page';
import { StatisticsPage } from './statistics/statistics-page';
import { VerifyPage } from './verify/verify-page';
import { SettingsPage } from './settings/settings-page';

export const routes: Routes = [
  { path: '', component: HomePage, pathMatch: 'full', title: 'LeoWay' },
  { path: 'route', component: RoutePage, title: 'Route and alerts' },
  { path: 'connect', component: ConnectPage, title: 'Connect WebUntis' },
  { path: 'privacy', component: PrivacyPage, title: 'Privacy' },
  { path: 'admin/feeds', component: AdminFeedsPage, title: 'Feed status · LeoWay' },
  { path: 'connections', component: PlaceholderPage, title: 'Other connections' },
  { path: 'disruptions', component: PlaceholderPage, title: 'Report disruption' },
  { path: 'lateness', component: LatenessPage, title: 'My lateness · LeoWay' },
  { path: 'statistics', component: StatisticsPage, title: 'Statistics · LeoWay' },
  { path: 'settings', component: SettingsPage, title: 'Settings · LeoWay' },
  { path: 'verify/:token', component: VerifyPage, title: 'Recorded delay · LeoWay' },
  { path: '**', redirectTo: '' },
];
