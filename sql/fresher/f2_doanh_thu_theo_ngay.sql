-- F2. Doanh thu theo ngày chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select cast(s.start_time as date) as ngay, count(*) as so_luot_dat, sum(b.total_amount) as doanh_thu
from bookings b
join showtimes s on b.showtime_id = s.id
where b.status = 'CONFIRMED'
group by cast(s.start_time as date)
order by ngay asc;
