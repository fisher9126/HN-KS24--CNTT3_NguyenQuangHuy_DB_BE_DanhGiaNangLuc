package vn.rikkei.cinemabox.showtime;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Showtime s set s.availableSeats = s.availableSeats - :qty "
            + "where s.id = :id and s.availableSeats >= :qty")
    int reserveSeats(@Param("id") Long id, @Param("qty") int qty);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Showtime s set s.availableSeats = s.availableSeats + :qty where s.id = :id")
    int releaseSeats(@Param("id") Long id, @Param("qty") int qty);

    @Query("select s from Showtime s join fetch s.room "
            + "where s.movie.id = :movieId order by s.startTime asc, s.id asc")
    List<Showtime> findByMovieIdOrderByStartTime(@Param("movieId") Long movieId);
}
