import { Component, inject } from '@angular/core';
import { CurrentUser } from '../auth/current-user';

/** Landing page after login: says which screens the user's role gives access to. */
@Component({
  selector: 'app-home',
  templateUrl: './home.html',
})
export class Home {
  protected readonly currentUser = inject(CurrentUser);
}
