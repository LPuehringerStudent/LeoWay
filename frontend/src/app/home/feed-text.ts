import { FeedState } from '../core/feed-health';

/** The Linz AG feed state in words, for Home and the guest page. */
export function feedText(state: FeedState | undefined): string {
  switch (state) {
    case 'OK':
      return 'Working';
    case 'STALE':
      return 'No update for over five minutes';
    case 'DOWN':
      return 'Not available right now';
    case 'UNKNOWN':
      return 'Starting up';
    case 'OFFLINE':
      return 'LeoWay server not reachable';
    default:
      return 'Checking';
  }
}
