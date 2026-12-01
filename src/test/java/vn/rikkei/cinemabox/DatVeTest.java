package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class DatVeTest {

    private static final long KHACH_GOLD = 1;
    private static final long KHACH_THUONG = 2;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private Long taoSuatChieu(long gia, int soGhe) {
        jdbc.update("insert into showtimes (movie_id, room_id, start_time, price, available_seats) "
                + "values (1, 1, '2027-01-01 10:00:00', ?, ?)", gia, soGhe);
        return jdbc.queryForObject("select max(id) from showtimes", Long.class);
    }

    private int soGhe(Long suat) {
        return jdbc.queryForObject("select available_seats from showtimes where id = ?", Integer.class, suat);
    }

    private int soBookingConfirmed(Long suat) {
        return jdbc.queryForObject(
                "select count(*) from bookings where showtime_id = ? and status = 'CONFIRMED'", Integer.class, suat);
    }

    private int soBooking(Long suat) {
        return jdbc.queryForObject("select count(*) from bookings where showtime_id = ?", Integer.class, suat);
    }

    private Long bookingMoiNhat(Long suat) {
        return jdbc.queryForObject("select max(id) from bookings where showtime_id = ?", Long.class, suat);
    }

    private ResultActions datVe(long khach, Long suat, int soLuong) throws Exception {
        return guiBody(String.format("{\"customerId\":%d,\"showtimeId\":%d,\"quantity\":%d}", khach, suat, soLuong));
    }

    private ResultActions guiBody(String body) throws Exception {
        return mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void datVeHopLe_truGheVaLuuVeDungTien() throws Exception {
        Long suat = taoSuatChieu(100000, 10);

        datVe(KHACH_THUONG, suat, 2)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value((int) KHACH_THUONG))
                .andExpect(jsonPath("$.showtimeId").value(suat.intValue()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(200000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").value(startsWith("PAY-")));

        assertEquals(8, soGhe(suat));
        assertEquals(1, soBookingConfirmed(suat));
    }

    @Test
    void khachGold_giam5PhanTramLamTronXuong() throws Exception {
        Long suat = taoSuatChieu(100001, 10);

        datVe(KHACH_GOLD, suat, 3)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(285002));

        assertEquals(7, soGhe(suat));
    }

    @Test
    void thanhToanBiTuChoi_hoanTacDuLieu() throws Exception {
        Long suat = taoSuatChieu(300000, 10);

        datVe(KHACH_THUONG, suat, 5)
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        assertEquals(10, soGhe(suat));
        assertEquals(0, soBooking(suat));
    }

    @Test
    void khongDuGhe_409_khongDoiDuLieu() throws Exception {
        Long suat = taoSuatChieu(100000, 3);

        datVe(KHACH_THUONG, suat, 4)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(3, soGhe(suat));
        assertEquals(0, soBooking(suat));
    }

    @Test
    void datDungBangSoGheConLai_roiHetGhe() throws Exception {
        Long suat = taoSuatChieu(100000, 3);

        datVe(KHACH_THUONG, suat, 3).andExpect(status().isCreated());
        assertEquals(0, soGhe(suat));

        datVe(KHACH_THUONG, suat, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));
        assertEquals(0, soGhe(suat));
        assertEquals(1, soBooking(suat));
    }

    @Test
    void duLieuSai_400_validationFailed() throws Exception {
        Long suat = taoSuatChieu(100000, 10);

        datVe(KHACH_THUONG, suat, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        datVe(KHACH_THUONG, suat, 6)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        guiBody("{\"showtimeId\":" + suat + ",\"quantity\":1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("customerId"));

        guiBody("{\"customerId\":2,\"showtimeId\":" + suat + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        guiBody("{hỏng")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        assertEquals(10, soGhe(suat));
        assertEquals(0, soBooking(suat));
    }

    @Test
    void khachHoacSuatKhongTonTai_404() throws Exception {
        Long suat = taoSuatChieu(100000, 10);

        datVe(9999, suat, 1)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        datVe(KHACH_THUONG, 999999L, 1)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        assertEquals(10, soGhe(suat));
        assertEquals(0, soBooking(suat));
    }

    @Test
    void huyVe_traGheVaDoiTrangThai() throws Exception {
        Long suat = taoSuatChieu(100000, 10);
        datVe(KHACH_THUONG, suat, 3).andExpect(status().isCreated());
        assertEquals(7, soGhe(suat));
        Long ve = bookingMoiNhat(suat);

        mvc.perform(post("/api/bookings/" + ve + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ve.intValue()))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.quantity").value(3));

        assertEquals(10, soGhe(suat));
        assertEquals(0, soBookingConfirmed(suat));
    }

    @Test
    void huyVeHaiLan_409_khongTraGheLanHai() throws Exception {
        Long suat = taoSuatChieu(100000, 10);
        datVe(KHACH_THUONG, suat, 2).andExpect(status().isCreated());
        Long ve = bookingMoiNhat(suat);

        mvc.perform(post("/api/bookings/" + ve + "/cancel")).andExpect(status().isOk());

        mvc.perform(post("/api/bookings/" + ve + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        assertEquals(10, soGhe(suat));
    }

    @Test
    void huyVeKhongTonTai_404() throws Exception {
        mvc.perform(post("/api/bookings/999999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void coSoDuLieuTuChanSoGheAm() {
        Long suat = taoSuatChieu(100000, 5);

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update showtimes set available_seats = -1 where id = ?", suat));

        assertEquals(5, soGhe(suat));
    }
}
