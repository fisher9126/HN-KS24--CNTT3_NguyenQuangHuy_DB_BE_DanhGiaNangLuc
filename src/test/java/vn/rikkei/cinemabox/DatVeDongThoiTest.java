package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class DatVeDongThoiTest {

    private static final long KHACH_THUONG = 2;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private Long taoSuatChieu(long gia, int soGhe) {
        jdbc.update("insert into showtimes (movie_id, room_id, start_time, price, available_seats) "
                + "values (1, 1, '2027-01-02 10:00:00', ?, ?)", gia, soGhe);
        return jdbc.queryForObject("select max(id) from showtimes", Long.class);
    }

    private int soGhe(Long suat) {
        return jdbc.queryForObject("select available_seats from showtimes where id = ?", Integer.class, suat);
    }

    private int soBookingConfirmed(Long suat) {
        return jdbc.queryForObject(
                "select count(*) from bookings where showtime_id = ? and status = 'CONFIRMED'", Integer.class, suat);
    }

    private int tongVeConfirmed(Long suat) {
        return jdbc.queryForObject(
                "select coalesce(sum(quantity), 0) from bookings where showtime_id = ? and status = 'CONFIRMED'",
                Integer.class, suat);
    }

    private int soBookingThieuMaThanhToan(Long suat) {
        return jdbc.queryForObject(
                "select count(*) from bookings where showtime_id = ? and status = 'CONFIRMED' and payment_ref is null",
                Integer.class, suat);
    }

    private String body(Long suat, int soLuong) {
        return String.format("{\"customerId\":%d,\"showtimeId\":%d,\"quantity\":%d}", KHACH_THUONG, suat, soLuong);
    }

    private List<Integer> guiDongThoi(List<String> bodies) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(bodies.size());
        CountDownLatch sanSang = new CountDownLatch(bodies.size());
        CountDownLatch xuatPhat = new CountDownLatch(1);
        List<Future<Integer>> ketQua = new ArrayList<>();
        for (String body : bodies) {
            ketQua.add(pool.submit(() -> {
                sanSang.countDown();
                xuatPhat.await();
                return mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn().getResponse().getStatus();
            }));
        }
        sanSang.await();
        xuatPhat.countDown();
        List<Integer> maTraVe = new ArrayList<>();
        for (Future<Integer> f : ketQua) {
            maTraVe.add(f.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return maTraVe;
    }

    private long dem(List<Integer> maTraVe, int ma) {
        return maTraVe.stream().filter(m -> m == ma).count();
    }

    @Test
    void banDungSoGheDuocPhep_khongBanVuot() throws Exception {
        Long suat = taoSuatChieu(50000, 10);
        List<String> bodies = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            bodies.add(body(suat, 1));
        }

        List<Integer> maTraVe = guiDongThoi(bodies);

        assertEquals(10, dem(maTraVe, 201));
        assertEquals(20, dem(maTraVe, 409));
        assertEquals(0, soGhe(suat));
        assertEquals(10, soBookingConfirmed(suat));
        assertEquals(0, soBookingThieuMaThanhToan(suat));
    }

    @Test
    void haiSuatChieuCungLuc_khongSuatNaoBanVuot() throws Exception {
        Long suatA = taoSuatChieu(50000, 5);
        Long suatB = taoSuatChieu(50000, 7);
        List<String> bodies = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            bodies.add(body(suatA, 1));
            bodies.add(body(suatB, 1));
        }

        List<Integer> maTraVe = guiDongThoi(bodies);

        assertEquals(12, dem(maTraVe, 201));
        assertEquals(12, dem(maTraVe, 409));
        assertEquals(0, soGhe(suatA));
        assertEquals(0, soGhe(suatB));
        assertEquals(5, tongVeConfirmed(suatA));
        assertEquals(7, tongVeConfirmed(suatB));
    }

    @Test
    void dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung() throws Exception {
        Long suat = taoSuatChieu(250000, 20);
        List<String> hopLe = new ArrayList<>();
        List<String> biTuChoi = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            hopLe.add(body(suat, 4));
            biTuChoi.add(body(suat, 5));
        }
        List<String> tatCa = new ArrayList<>(hopLe);
        tatCa.addAll(biTuChoi);

        List<Integer> maTraVe = guiDongThoi(tatCa);

        assertEquals(5, dem(maTraVe.subList(0, 5), 201));
        for (Integer ma : maTraVe.subList(5, 10)) {
            assertTrue(ma == 402 || ma == 409, "ma tra ve bat thuong: " + ma);
        }
        assertEquals(0, soGhe(suat));
        assertEquals(20, tongVeConfirmed(suat));
        assertEquals(5, soBookingConfirmed(suat));
        assertEquals(0, soBookingThieuMaThanhToan(suat));
    }
}
