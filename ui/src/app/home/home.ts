import { DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CurrentUser } from '../auth/current-user';
import { Icon } from '../shared/icon';
import { Pulse } from '../shared/pulse';

/**
 * Landing page after login: one tile per screen the user's role opens, each with its live
 * number, and the path every payment takes, as a strip of steps.
 */
@Component({
  selector: 'app-home',
  imports: [DatePipe, RouterLink, Icon],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  protected readonly currentUser = inject(CurrentUser);
  protected readonly pulse = inject(Pulse);
  protected readonly today = new Date();
}
