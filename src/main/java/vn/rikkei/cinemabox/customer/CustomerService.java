package vn.rikkei.cinemabox.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.BadRequestException;
import vn.rikkei.cinemabox.common.DuplicateResourceException;
import vn.rikkei.cinemabox.common.PageResponse;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

@Service
@Transactional(readOnly = true)
public class CustomerService {

    static final int MIN_SIZE = 1;
    static final int MAX_SIZE = 25;
    static final String STANDARD = "STANDARD";
    static final String GOLD = "GOLD";

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest req) {
        if (customerRepository.existsByEmail(req.email())) {
            throw new DuplicateResourceException("Email đã tồn tại: " + req.email());
        }
        Customer c = new Customer();
        c.setFullName(req.fullName());
        c.setEmail(req.email());
        c.setPhone(req.phone());
        c.setMemberLevel(req.memberLevel() == null ? STANDARD : req.memberLevel());
        return CustomerResponse.from(customerRepository.save(c));
    }

    public CustomerResponse getById(Long id) {
        Customer c = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + id));
        return CustomerResponse.from(c);
    }

    public PageResponse<CustomerResponse> list(int page, int size, String memberLevel) {
        if (page < 0) {
            throw new BadRequestException("page phải >= 0");
        }
        if (size < MIN_SIZE || size > MAX_SIZE) {
            throw new BadRequestException("size phải từ " + MIN_SIZE + " đến " + MAX_SIZE);
        }
        if (memberLevel != null && !STANDARD.equals(memberLevel) && !GOLD.equals(memberLevel)) {
            throw new BadRequestException("memberLevel chỉ nhận STANDARD hoặc GOLD");
        }
        PageRequest pageable = PageRequest.of(page, size, Sort.by("id").ascending());
        Page<Customer> result = (memberLevel == null)
                ? customerRepository.findAll(pageable)
                : customerRepository.findByMemberLevel(memberLevel, pageable);
        return PageResponse.from(result.map(CustomerResponse::from));
    }
}
