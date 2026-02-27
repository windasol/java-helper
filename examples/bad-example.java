/**
 * [나쁜 예제] - 5가지 카테고리 모두에서 문제를 포함하는 코드
 * /review 커맨드로 분석하면 각 카테고리별 문제점을 확인할 수 있습니다.
 */

// === God Class: SRP 위반, 여러 책임이 하나의 클래스에 혼재 ===
@Service
public class OrderService {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private JavaMailSender mailSender;

    // [SRP 위반] 주문 생성 + 검증 + 할인 계산 + 재고 차감 + 이메일 발송이 모두 한 메서드에
    // [DIP 위반] 구체 클래스(JavaMailSender)에 직접 의존
    // [@Transactional 누락] 데이터 변경인데 트랜잭션이 없음
    public Order createOrder(Map<String, Object> params) {

        // [입력 검증 없음] params가 null이거나 필수 키가 없을 수 있음
        Long userId = (Long) params.get("userId");
        Long productId = (Long) params.get("productId");
        int quantity = (int) params.get("quantity");

        // [NPE 가능] findById 결과가 null일 수 있음
        User user = userRepository.findById(userId).get();
        Product product = productRepository.findById(productId).get();

        // [Anemic Domain Model] 도메인 로직이 Service에 있음
        // [BigDecimal 연산 오류] scale 미지정으로 ArithmeticException 가능
        BigDecimal totalPrice = product.getPrice().multiply(new BigDecimal(quantity));

        // [OCP 위반] 새 등급 추가 시 코드 수정 필요
        if (user.getGrade().equals("VIP")) {
            totalPrice = totalPrice.multiply(new BigDecimal("0.9"));
        } else if (user.getGrade().equals("GOLD")) {
            totalPrice = totalPrice.multiply(new BigDecimal("0.95"));
        } else if (user.getGrade().equals("SILVER")) {
            totalPrice = totalPrice.multiply(new BigDecimal("0.97"));
        }

        // [동시성 이슈] check-then-act 패턴, 재고가 동시에 차감될 수 있음
        if (product.getStock() < quantity) {
            throw new RuntimeException("재고 부족");
        }
        product.setStock(product.getStock() - quantity);
        productRepository.save(product);

        // [가변 객체 + setter 남용] Order가 불변이 아님
        Order order = new Order();
        order.setUserId(userId);
        order.setProductId(productId);
        order.setQuantity(quantity);
        order.setTotalPrice(totalPrice);
        order.setStatus("PENDING");  // [타입 안전성] String 대신 Enum을 사용해야 함
        order.setCreatedAt(new Date());  // [레거시 API] java.util.Date 사용

        orderRepository.save(order);

        // [리소스 누수 가능] 이메일 발송 실패 시 예외 처리 없음
        // [SRP 위반] 주문 서비스에서 이메일 발송까지 담당
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(user.getEmail());
        message.setSubject("주문 완료");
        message.setText("주문이 완료되었습니다. 주문번호: " + order.getId());
        mailSender.send(message);

        return order;
    }

    // [N+1 쿼리] 주문 목록 조회 후 각 주문의 상품 정보를 개별 조회
    public List<Map<String, Object>> getOrderList(Long userId) {
        List<Order> orders = orderRepository.findByUserId(userId);
        List<Map<String, Object>> result = new ArrayList<>();

        for (Order order : orders) {
            Map<String, Object> map = new HashMap<>();
            map.put("order", order);

            // [N+1] 루프 내 개별 DB 조회
            Product product = productRepository.findById(order.getProductId()).get();
            map.put("productName", product.getName());
            map.put("productPrice", product.getPrice());

            result.add(map);
        }

        return result;  // [타입 안전성] Map<String, Object> 대신 DTO를 사용해야 함
    }

    // [빈 catch 블록] 예외를 삼키고 있음
    public void cancelOrder(Long orderId) {
        try {
            Order order = orderRepository.findById(orderId).get();
            order.setStatus("CANCELLED");
            orderRepository.save(order);

            // 재고 복원
            Product product = productRepository.findById(order.getProductId()).get();
            product.setStock(product.getStock() + order.getQuantity());
            productRepository.save(product);
        } catch (Exception e) {
            // 아무것도 하지 않음 - 에러가 사라짐
        }
    }

    // [메모리 낭비] 전체 데이터를 메모리에 올려서 필터링
    // [성능 문제] DB에서 필터링해야 할 것을 애플리케이션에서 처리
    public List<Order> getActiveOrders() {
        List<Order> allOrders = orderRepository.findAll();  // 전체 로딩
        List<Order> activeOrders = new ArrayList<>();

        for (Order order : allOrders) {
            if (order.getStatus().equals("ACTIVE")) {
                activeOrders.add(order);
            }
        }

        return activeOrders;
    }

    // [보안 취약점] SQL Injection 가능
    public List<Order> searchOrders(String keyword) {
        String sql = "SELECT * FROM orders WHERE description LIKE '%" + keyword + "%'";
        return orderRepository.executeNativeQuery(sql);
    }

    // [민감 정보 로깅]
    public void processPayment(String cardNumber, String cvv, BigDecimal amount) {
        System.out.println("결제 처리: 카드번호=" + cardNumber + ", CVV=" + cvv + ", 금액=" + amount);

        // 결제 로직...
    }
}
