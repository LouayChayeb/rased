import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CurrentUser } from '../auth/current-user';

/** Landing page after login: says which screens the user's role gives access to. */
@Component({
  selector: 'app-home',
  imports: [RouterLink],
  templateUrl: './home.html',
})
export class Home {
  protected readonly currentUser = inject(CurrentUser);
}
