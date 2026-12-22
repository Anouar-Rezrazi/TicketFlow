import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Auth, Role } from './core/auth/auth';
import { CustomerSession } from './core/session/customer-session';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  protected readonly session = inject(CustomerSession);
  protected readonly auth = inject(Auth);

  protected signOut(): void {
    this.session.forget(); // the next person on this device must not see this profile
    this.auth.logout();
  }
  protected readonly year = new Date().getFullYear();
  protected readonly roleLabels: Record<Role, string> = { ADMIN: 'Admin', ORGANIZER: 'Organiser', CUSTOMER: 'Customer' };
}
