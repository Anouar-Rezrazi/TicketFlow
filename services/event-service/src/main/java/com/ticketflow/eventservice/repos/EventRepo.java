package com.ticketflow.eventservice.repos;

import com.ticketflow.eventservice.entities.Event;
import com.ticketflow.eventservice.entities.EventStatus;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface EventRepo extends JpaRepository<Event, Long> {

    /** An empty venue matches every venue. The pattern is a LIKE pattern escaped with '!'. */
    @Query("""
            select e from Event e
            where e.status = :status
              and (:venue = '' or lower(e.venue) = lower(:venue))
              and (lower(e.title) like lower(:pattern) escape '!'
                   or lower(e.venue) like lower(:pattern) escape '!'
                   or lower(e.description) like lower(:pattern) escape '!')
            """)
    Page<Event> search(@Param("status") EventStatus status, @Param("venue") String venue,
                       @Param("pattern") String pattern, Pageable pageable);

    @Query("select distinct e.venue from Event e where e.status = :status order by e.venue")
    List<String> findVenues(@Param("status") EventStatus status);
}
