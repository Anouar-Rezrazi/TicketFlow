/**
 * TypeScript contracts for the TicketFlow REST APIs, as exposed through the API gateway.
 * Keep them aligned with the Java records in services/*\/dto (see web-frontend/README.md).
 * Instants are ISO-8601 strings in UTC; BigDecimal prices arrive as JSON numbers.
 */

/** One page of a paginated list (PageResponse in every service). `page` is zero-based. */
export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

// event-service: EventStatus, EventRequest, EventResponse
export type EventStatus = 'DRAFT' | 'PUBLISHED' | 'CLOSED';

export interface EventRequest {
  title: string;
  description: string | null;
  venue: string;
  startsAt: string;
  price: number;
  capacity: number;
}

export interface EventResponse {
  id: number;
  title: string;
  description: string | null;
  venue: string;
  startsAt: string;
  price: number;
  capacity: number;
  status: EventStatus;
  createdAt: string;
}

// customer-service: CustomerRequest, CustomerResponse
export interface CustomerRequest {
  firstName: string;
  lastName: string;
  email: string;
  phone: string | null;
}

export interface CustomerResponse {
  id: number;
  firstName: string;
  lastName: string;
  email: string;
  phone: string | null;
  createdAt: string;
}

// booking-service: BookingStatus, BookingRequest, BookingResponse
/** PENDING = seats held temporarily until expiresAt; EXPIRED = the hold ran out and the seats were released. */
export type BookingStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED';

export interface BookingRequest {
  eventId: number;
  /** Optional: booking-service books for the signed-in account's own profile. */
  customerId?: number;
  seats: number;
}

export interface BookingResponse {
  id: number;
  eventId: number;
  customerId: number;
  seats: number;
  status: BookingStatus;
  /** Null when booking-service could not reach event-service (graceful degradation). */
  eventTitle: string | null;
  createdAt: string;
  /** End of the temporary hold while PENDING; null otherwise. */
  expiresAt: string | null;
}

/** Seats held by the active bookings of an event. */
export interface BookedSeatsResponse {
  eventId: number;
  seats: number;
}

/** RFC 9457 error body returned by every business service. */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
}
