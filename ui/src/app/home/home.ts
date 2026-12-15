import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { AdminApi } from '../admin/admin-api';
import { CasesApi } from '../alerts/cases-api';
import { CurrentUser, Role } from '../auth/current-user';
import { Icon, IconName } from '../ui/icon';

interface Step {
  readonly icon: IconName;
  readonly title: string;
  readonly caption: string;
  /** Who acts at this step; the user's own steps are highlighted. */
  readonly actors: readonly Role[];
}

/**
 * Landing page after login: the screens the user's role opens, each with a live number, and the
 * path every payment takes, with the user's own part in it lit up.
 */
@Component({
  selector: 'app-home',
  imports: [RouterLink, Icon],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  protected readonly currentUser = inject(CurrentUser);
  private readonly cases = inject(CasesApi);
  private readonly admin = inject(AdminApi);

  private readonly reviewer = computed(
    () => this.currentUser.hasRole('analyst') || this.currentUser.hasRole('supervisor'),
  );

  /** Only the calls the role may make; the others stay idle (params undefined). */
  protected readonly open = rxResource({
    params: () => (this.reviewer() ? true : undefined),
    stream: () => this.cases.queue(0, 1),
  });
  protected readonly waiting = rxResource({
    params: () => (this.currentUser.hasRole('supervisor') ? true : undefined),
    stream: () => this.cases.pendingApprovals(),
  });
  protected readonly lists = rxResource({
    params: () => (this.currentUser.hasRole('admin') ? true : undefined),
    stream: () => this.admin.listVersions(),
  });
  protected readonly listsInUse = computed(() =>
    this.lists.hasValue() ? this.lists.value().filter((v) => v.current).length : null,
  );

  protected readonly steps: readonly Step[] = [
    {
      icon: 'payment',
      title: $localize`:@@flow.in:Payment in`,
      caption: $localize`:@@flow.inCaption:From a bank channel`,
      actors: [],
    },
    {
      icon: 'scan',
      title: $localize`:@@flow.screen:Screened`,
      caption: $localize`:@@flow.screenCaption:Names vs OFAC + UN · behaviour rules`,
      actors: ['admin'],
    },
    {
      icon: 'pause',
      title: $localize`:@@flow.hold:Pass or hold`,
      caption: $localize`:@@flow.holdCaption:Any doubt → held`,
      actors: [],
    },
    {
      icon: 'inbox',
      title: $localize`:@@flow.review:Analyst review`,
      caption: $localize`:@@flow.reviewCaption:Clear or escalate, with a reason`,
      actors: ['analyst', 'supervisor'],
    },
    {
      icon: 'users',
      title: $localize`:@@flow.second:Second approval`,
      caption: $localize`:@@flow.secondCaption:Risky calls need two people`,
      actors: ['supervisor'],
    },
  ];

  protected mine(step: Step): boolean {
    return step.actors.some((r) => this.currentUser.hasRole(r));
  }
}
