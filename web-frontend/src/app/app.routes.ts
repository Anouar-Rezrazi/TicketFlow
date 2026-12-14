import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'events' },
  {
    path: 'events',
    title: 'Events · TicketFlow',
    loadComponent: () => import('./features/catalog/catalog').then((m) => m.Catalog),
  },
  {
    path: 'events/:id',
    title: 'Event · TicketFlow',
    loadComponent: () => import('./features/event-detail/event-detail').then((m) => m.EventDetail),
  },
  {
    path: 'bookings',
    title: 'My bookings · TicketFlow',
    loadComponent: () => import('./features/bookings/my-bookings').then((m) => m.MyBookings),
  },
  {
    path: 'bookings/:id',
    title: 'Booking · TicketFlow',
    loadComponent: () => import('./features/bookings/booking-detail').then((m) => m.BookingDetail),
  },
  {
    path: 'profile',
    title: 'Profile · TicketFlow',
    loadComponent: () => import('./features/profile/profile').then((m) => m.Profile),
  },
  {
    path: 'admin',
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'events' },
      {
        path: 'events',
        title: 'Manage events · TicketFlow',
        loadComponent: () => import('./features/admin/admin-events').then((m) => m.AdminEvents),
      },
      {
        path: 'events/new',
        title: 'New event · TicketFlow',
        loadComponent: () => import('./features/admin/event-form').then((m) => m.EventForm),
      },
      {
        path: 'events/:id/edit',
        title: 'Edit event · TicketFlow',
        loadComponent: () => import('./features/admin/event-form').then((m) => m.EventForm),
      },
    ],
  },
  {
    path: '**',
    title: 'Page not found · TicketFlow',
    loadComponent: () => import('./features/not-found').then((m) => m.NotFound),
  },
];
