import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { AdminApi } from '../admin/admin-api';
import { ConsoleApi, SystemHealth } from '../console/console-api';
import { AgoPipe } from '../shared/ago';
import { Icon, IconName } from '../shared/icon';
import { PageHeader, StateView } from '../shared/ui';

/** How often the checks run again while the screen is open. */
const REFRESH_MS = 30_000;

/** Known checks get a plain name and an icon; anything else shows as the server names it. */
const KNOWN: Record<string, { label: string; icon: IconName }> = {
  db: { label: $localize`:@@system.c.db:Database`, icon: 'database' },
  redis: { label: $localize`:@@system.c.redis:Counters (Redis)`, icon: 'zap' },
  kafka: { label: $localize`:@@system.c.kafka:Event stream (Kafka)`, icon: 'arrows' },
  elasticsearch: {
    label: $localize`:@@system.c.search:Name search`,
    icon: 'search',
  },
  anomaly: { label: $localize`:@@system.c.anomaly:Anomaly model`, icon: 'activity' },
  anomalyModel: { label: $localize`:@@system.c.anomaly:Anomaly model`, icon: 'activity' },
  diskSpace: { label: $localize`:@@system.c.disk:Disk space`, icon: 'server' },
  ping: { label: $localize`:@@system.c.ping:Application`, icon: 'radar' },
  livenessState: { label: $localize`:@@system.c.live:Running`, icon: 'radar' },
  readinessState: { label: $localize`:@@system.c.ready:Accepting payments`, icon: 'check' },
  ssl: { label: $localize`:@@system.c.ssl:Certificates`, icon: 'lock' },
};

export interface ComponentView {
  readonly name: string;
  readonly label: string;
  readonly icon: IconName;
  readonly up: boolean;
  readonly status: string;
  readonly millis: number;
}

export function componentViews(h: SystemHealth): ComponentView[] {
  return h.components.map((c) => {
    const known = KNOWN[c.name] ?? KNOWN[c.name.split('/')[0]];
    return {
      name: c.name,
      label: known
        ? known.label + (c.name.includes('/') ? ` · ${c.name.split('/')[1]}` : '')
        : c.name,
      icon: known?.icon ?? 'server',
      up: c.status === 'UP',
      status: c.status,
      millis: c.millis,
    };
  });
}

/**
 * System Monitoring (admin): every health check the server runs, its state and how long it took,
 * refreshed every 30 seconds; and the list versions screening uses right now.
 */
@Component({
  selector: 'app-system-monitoring',
  imports: [DatePipe, AgoPipe, Icon, PageHeader, StateView],
  templateUrl: './system-monitoring.html',
  styleUrl: './system-monitoring.scss',
})
export class SystemMonitoring {
  private readonly api = inject(ConsoleApi);
  private readonly admin = inject(AdminApi);

  protected readonly health = rxResource({ stream: () => this.api.systemHealth() });
  protected readonly versions = rxResource({ stream: () => this.admin.listVersions() });

  protected readonly h = computed(() => (this.health.hasValue() ? this.health.value() : undefined));
  protected readonly components = computed(() => {
    const h = this.h();
    return h ? componentViews(h) : [];
  });
  protected readonly failing = computed(() => this.components().filter((c) => !c.up).length);
  protected readonly current = computed(() =>
    ((this.versions.hasValue() ? this.versions.value() : undefined) ?? []).filter((v) => v.current),
  );

  constructor() {
    const timer = setInterval(() => this.health.reload(), REFRESH_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected forbidden(): boolean {
    return (this.health.error() as { status?: number } | undefined)?.status === 403;
  }
}
