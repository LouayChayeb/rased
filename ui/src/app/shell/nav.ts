import { Role } from '../auth/current-user';
import { IconName } from '../shared/icon';

export type NavGroup = 'workspace' | 'intelligence' | 'governance';

export interface NavItem {
  readonly path: string;
  readonly label: string;
  readonly icon: IconName;
  readonly group: NavGroup;
  /** Who sees it in the menu; the API still checks every call. */
  readonly roles: readonly Role[];
  /** Built screens only: the menu never links to a page that isn't there yet. */
  readonly ready?: boolean;
}

const REVIEW: readonly Role[] = ['analyst', 'supervisor'];
const ADMIN: readonly Role[] = ['admin'];

export const GROUP_LABELS: Record<NavGroup, string> = {
  workspace: $localize`:@@nav.group.workspace:Workspace`,
  intelligence: $localize`:@@nav.group.intelligence:Intelligence`,
  governance: $localize`:@@nav.group.governance:Governance`,
};

/** The whole menu, in order. The router and the search box read it too. */
export const NAV: readonly NavItem[] = [
  {
    path: '/dashboard',
    label: $localize`:@@nav.dashboard:Dashboard`,
    icon: 'grid',
    group: 'workspace',
    roles: REVIEW,
    ready: true,
  },
  {
    path: '/payments',
    label: $localize`:@@nav.payments:Payment Monitoring`,
    icon: 'arrows',
    group: 'workspace',
    roles: REVIEW,
    ready: true,
  },
  {
    path: '/alerts',
    label: $localize`:@@nav.alerts:Alerts`,
    icon: 'alert',
    group: 'workspace',
    roles: REVIEW,
    ready: true,
  },
  {
    path: '/cases',
    label: $localize`:@@nav.cases:Case Management`,
    icon: 'folder',
    group: 'workspace',
    roles: REVIEW,
    ready: true,
  },
  {
    path: '/approvals',
    label: $localize`:@@nav.approvals:Approvals`,
    icon: 'users',
    group: 'workspace',
    roles: ['supervisor'],
    ready: true,
  },
  {
    path: '/entities',
    label: $localize`:@@nav.entities:Entity Explorer`,
    icon: 'network',
    group: 'workspace',
    roles: REVIEW,
    ready: true,
  },
  {
    path: '/lists',
    label: $localize`:@@nav.lists:Sanctions Lists`,
    icon: 'database',
    group: 'intelligence',
    roles: ADMIN,
    ready: true,
  },
  {
    path: '/behaviour',
    label: $localize`:@@nav.behaviour:Behavioral Monitoring`,
    icon: 'activity',
    group: 'intelligence',
    roles: REVIEW,
  },
  {
    path: '/analytics',
    label: $localize`:@@nav.analytics:Analytics`,
    icon: 'chart',
    group: 'intelligence',
    roles: ['analyst', 'supervisor', 'admin'],
  },
  {
    path: '/assistant',
    label: $localize`:@@nav.assistant:AI Assistant`,
    icon: 'sparkles',
    group: 'intelligence',
    roles: REVIEW,
  },
  {
    path: '/audit',
    label: $localize`:@@nav.audit:Audit Trail`,
    icon: 'link',
    group: 'governance',
    roles: ADMIN,
    ready: true,
  },
  {
    path: '/system',
    label: $localize`:@@nav.system:System Monitoring`,
    icon: 'server',
    group: 'governance',
    roles: ADMIN,
    ready: true,
  },
  {
    path: '/settings',
    label: $localize`:@@nav.settings:Settings`,
    icon: 'settings',
    group: 'governance',
    roles: ['analyst', 'supervisor', 'admin'],
    ready: true,
  },
];

export function navFor(roles: readonly Role[]): NavItem[] {
  return NAV.filter((n) => n.ready && n.roles.some((r) => roles.includes(r)));
}

export function navByPath(url: string): NavItem | undefined {
  const path = '/' + (url.split('?')[0].split('/')[1] ?? '');
  return NAV.find((n) => n.path === path);
}
