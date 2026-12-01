package vn.rikkei.cinemabox.booking;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
public class BookingService {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String GOLD = "GOLD";

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;
    private final TransactionTemplate tx;
    private final Map<Long, ReentrantLock> showtimeLocks = new ConcurrentHashMap<>();

    public BookingService(BookingRepository bookingRepository,
                          CustomerRepository customerRepository,
                          ShowtimeRepository showtimeRepository,
                          PaymentGateway paymentGateway,
                          PlatformTransactionManager transactionManager) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public BookingResponse create(CreateBookingRequest req) {
        long total = quote(req);
        ReentrantLock lock = showtimeLocks.computeIfAbsent(req.showtimeId(), k -> new ReentrantLock(true));
        lock.lock();
        try {
            reserveSeats(req);
            String paymentRef = charge(req, total);
            return confirm(req, total, paymentRef);
        } finally {
            lock.unlock();
        }
    }

    public BookingResponse cancel(Long id) {
        return tx.execute(status -> {
            Booking booking = bookingRepository.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));
            Long showtimeId = booking.getShowtime().getId();
            int quantity = booking.getQuantity();
            if (!CONFIRMED.equals(booking.getStatus()) || bookingRepository.markCancelled(id) == 0) {
                throw new InvalidStateException("Vé id=" + id + " không ở trạng thái CONFIRMED");
            }
            showtimeRepository.releaseSeats(showtimeId, quantity);
            return BookingResponse.from(bookingRepository.findById(id).orElseThrow());
        });
    }

    private long quote(CreateBookingRequest req) {
        Long total = tx.execute(status -> {
            Customer customer = customerRepository.findById(req.customerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId()));
            Showtime showtime = showtimeRepository.findById(req.showtimeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId()));
            long amount = showtime.getPrice() * req.quantity();
            return GOLD.equals(customer.getMemberLevel()) ? amount * 95 / 100 : amount;
        });
        return total;
    }

    private void reserveSeats(CreateBookingRequest req) {
        tx.executeWithoutResult(status -> {
            if (showtimeRepository.reserveSeats(req.showtimeId(), req.quantity()) == 0) {
                throw new NotEnoughSeatsException("Suất chiếu id=" + req.showtimeId() + " không đủ ghế");
            }
        });
    }

    private String charge(CreateBookingRequest req, long total) {
        try {
            return paymentGateway.charge(req.customerId(), total);
        } catch (RuntimeException e) {
            releaseSeats(req);
            throw e;
        }
    }

    private BookingResponse confirm(CreateBookingRequest req, long total, String paymentRef) {
        try {
            return tx.execute(status -> {
                Booking booking = new Booking();
                booking.setCustomer(customerRepository.getReferenceById(req.customerId()));
                booking.setShowtime(showtimeRepository.getReferenceById(req.showtimeId()));
                booking.setQuantity(req.quantity());
                booking.setTotalAmount(total);
                booking.setStatus(CONFIRMED);
                booking.setPaymentRef(paymentRef);
                return BookingResponse.from(bookingRepository.save(booking));
            });
        } catch (RuntimeException e) {
            releaseSeats(req);
            throw e;
        }
    }

    private void releaseSeats(CreateBookingRequest req) {
        tx.executeWithoutResult(status -> showtimeRepository.releaseSeats(req.showtimeId(), req.quantity()));
    }
}
