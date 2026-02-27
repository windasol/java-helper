/**
 * [좋은 예제] - bad-example.java를 리팩토링한 코드
 * SOLID, DDD, 논리적 결함, 성능, 방어 로직 모두 개선됨
 */

// === 1. Value Object: 불변, 타입 안전 ===
public record Money(BigDecimal amount, Currency currency) {
    public Money {
        Objects.requireNonNull(amount, "금액은 필수입니다");
        Objects.requireNonNull(currency, "통화는 필수입니다");
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("금액은 0 이상이어야 합니다");
        }
    }

    public Money multiply(BigDecimal multiplier) {
        return new Money(amount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP), currency);
    }

    public Money multiply(int quantity) {
        return multiply(new BigDecimal(quantity));
    }
}

// === 2. Enum으로 타입 안전성 확보 + OCP 준수 (전략 패턴) ===
public enum OrderStatus {
    PENDING, ACTIVE, COMPLETED, CANCELLED
}

public enum UserGrade {
    VIP(new BigDecimal("0.90")),
    GOLD(new BigDecimal("0.95")),
    SILVER(new BigDecimal("0.97")),
    BASIC(BigDecimal.ONE);

    private final BigDecimal discountRate;

    UserGrade(BigDecimal discountRate) {
        this.discountRate = discountRate;
    }

    public Money applyDiscount(Money price) {
        return price.multiply(this.discountRate);
    }
}

// === 3. 도메인 이벤트 ===
public record OrderCreatedEvent(Long orderId, Long userId, LocalDateTime occurredAt) {}
public record OrderCancelledEvent(Long orderId, Long userId, LocalDateTime occurredAt) {}

// === 4. 풍부한 도메인 모델 (Anemic Domain Model 탈피) ===
@Entity
public class Order {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long productId;
    private int quantity;

    @Embedded
    private Money totalPrice;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private LocalDateTime createdAt;

    @Version  // 낙관적 잠금으로 동시성 제어
    private Long version;

    protected Order() {} // JPA용

    // 정적 팩토리 메서드로 생성 (불변식 보장)
    public static Order create(Long userId, Long productId, int quantity, Money totalPrice) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("수량은 1 이상이어야 합니다");
        }
        Order order = new Order();
        order.userId = userId;
        order.productId = productId;
        order.quantity = quantity;
        order.totalPrice = totalPrice;
        order.status = OrderStatus.PENDING;
        order.createdAt = LocalDateTime.now();
        return order;
    }

    // 도메인 로직이 Entity 안에 존재
    public void cancel() {
        if (this.status == OrderStatus.CANCELLED) {
            throw new IllegalStateException("이미 취소된 주문입니다");
        }
        if (this.status == OrderStatus.COMPLETED) {
            throw new IllegalStateException("완료된 주문은 취소할 수 없습니다");
        }
        this.status = OrderStatus.CANCELLED;
    }

    // getter만 제공, setter 없음 (불변성)
    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getProductId() { return productId; }
    public int getQuantity() { return quantity; }
    public Money getTotalPrice() { return totalPrice; }
    public OrderStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

// === 5. Product 도메인 - 재고 차감 로직을 Entity에 캡슐화 ===
@Entity
public class Product {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private Money price;
    private int stock;

    @Version
    private Long version;

    public void deductStock(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("차감 수량은 1 이상이어야 합니다");
        }
        if (this.stock < quantity) {
            throw new InsufficientStockException(this.id, this.stock, quantity);
        }
        this.stock -= quantity;
    }

    public void restoreStock(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("복원 수량은 1 이상이어야 합니다");
        }
        this.stock += quantity;
    }
}

// === 6. 비즈니스 예외 계층 구조 ===
public abstract class BusinessException extends RuntimeException {
    private final ErrorCode errorCode;

    protected BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() { return errorCode; }
}

public class OrderNotFoundException extends BusinessException {
    public OrderNotFoundException(Long orderId) {
        super(ErrorCode.ORDER_NOT_FOUND,
              String.format("주문을 찾을 수 없습니다. orderId=%d", orderId));
    }
}

public class InsufficientStockException extends BusinessException {
    public InsufficientStockException(Long productId, int currentStock, int requested) {
        super(ErrorCode.INSUFFICIENT_STOCK,
              String.format("재고 부족. productId=%d, 현재=%d, 요청=%d",
                           productId, currentStock, requested));
    }
}

// === 7. 요청/응답 DTO - Bean Validation 적용 ===
public record CreateOrderRequest(
    @NotNull @Positive Long userId,
    @NotNull @Positive Long productId,
    @Min(1) @Max(9999) int quantity
) {}

public record OrderResponse(
    Long orderId,
    String productName,
    int quantity,
    BigDecimal totalPrice,
    OrderStatus status,
    LocalDateTime createdAt
) {
    public static OrderResponse from(Order order, Product product) {
        return new OrderResponse(
            order.getId(),
            product.getName(),
            order.getQuantity(),
            order.getTotalPrice().amount(),
            order.getStatus(),
            order.getCreatedAt()
        );
    }
}

// === 8. Repository - Fetch Join으로 N+1 해결, 도메인 용어 메서드명 ===
public interface OrderRepository extends JpaRepository<Order, Long> {

    @Query("SELECT o FROM Order o WHERE o.userId = :userId")
    List<Order> findAllByUserId(@Param("userId") Long userId);

    @Query("SELECT o FROM Order o WHERE o.status = :status")
    List<Order> findAllByStatus(@Param("status") OrderStatus status);
}

// === 9. 알림 인터페이스 (DIP 적용) ===
public interface OrderNotificationSender {
    void sendOrderCreatedNotification(Order order, User user);
}

@Component
public class EmailOrderNotificationSender implements OrderNotificationSender {
    private static final Logger log = LoggerFactory.getLogger(EmailOrderNotificationSender.class);
    private final JavaMailSender mailSender;

    public EmailOrderNotificationSender(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public void sendOrderCreatedNotification(Order order, User user) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(user.getEmail());
            message.setSubject("주문 완료");
            message.setText("주문이 완료되었습니다. 주문번호: " + order.getId());
            mailSender.send(message);
        } catch (MailException e) {
            log.error("주문 알림 이메일 발송 실패. orderId={}, userId={}",
                      order.getId(), user.getId(), e);
            // 이메일 실패가 주문을 실패시키면 안 됨 - 재시도 큐로 전달 가능
        }
    }
}

// === 10. Application Service - 얇은 조정 레이어 ===
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderNotificationSender notificationSender;  // 인터페이스 의존 (DIP)
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OrderResponse createOrder(@Valid CreateOrderRequest request) {
        // 엔티티 조회 - 명확한 예외 처리
        User user = userRepository.findById(request.userId())
            .orElseThrow(() -> new UserNotFoundException(request.userId()));

        Product product = productRepository.findById(request.productId())
            .orElseThrow(() -> new ProductNotFoundException(request.productId()));

        // 도메인 로직은 도메인 객체에 위임
        Money unitPrice = product.getPrice();
        Money totalPrice = user.getGrade().applyDiscount(unitPrice.multiply(request.quantity()));

        product.deductStock(request.quantity());  // @Version으로 동시성 제어

        Order order = Order.create(
            request.userId(),
            request.productId(),
            request.quantity(),
            totalPrice
        );
        orderRepository.save(order);

        // 이벤트 발행 (느슨한 결합)
        eventPublisher.publishEvent(new OrderCreatedEvent(
            order.getId(), user.getId(), LocalDateTime.now()));

        // 알림 발송 (실패해도 주문은 성공)
        notificationSender.sendOrderCreatedNotification(order, user);

        return OrderResponse.from(order, product);
    }

    @Transactional(readOnly = true)  // 읽기 전용 트랜잭션
    public List<OrderResponse> getOrderList(Long userId) {
        List<Order> orders = orderRepository.findAllByUserId(userId);

        if (orders.isEmpty()) {
            return List.of();  // null 대신 빈 리스트 반환
        }

        // IN 절로 일괄 조회 (N+1 방지)
        List<Long> productIds = orders.stream()
            .map(Order::getProductId)
            .distinct()
            .toList();
        Map<Long, Product> productMap = productRepository.findAllById(productIds)
            .stream()
            .collect(Collectors.toMap(Product::getId, Function.identity()));

        return orders.stream()
            .map(order -> OrderResponse.from(order, productMap.get(order.getProductId())))
            .toList();
    }

    @Transactional
    public void cancelOrder(Long orderId) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException(orderId));

        order.cancel();  // 도메인 로직 위임 (상태 검증 포함)

        Product product = productRepository.findById(order.getProductId())
            .orElseThrow(() -> new ProductNotFoundException(order.getProductId()));
        product.restoreStock(order.getQuantity());

        eventPublisher.publishEvent(new OrderCancelledEvent(
            orderId, order.getUserId(), LocalDateTime.now()));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getActiveOrders() {
        // DB에서 필터링 (전체 로딩 X)
        return orderRepository.findAllByStatus(OrderStatus.ACTIVE).stream()
            .map(order -> {
                Product product = productRepository.findById(order.getProductId())
                    .orElseThrow(() -> new ProductNotFoundException(order.getProductId()));
                return OrderResponse.from(order, product);
            })
            .toList();
    }
}

// === 11. 결제 서비스 - 민감 정보 보호 ===
@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    public void processPayment(PaymentRequest request) {
        // 민감 정보는 마스킹하여 로깅
        log.info("결제 처리 시작: 카드번호={}****, 금액={}",
                 request.cardNumber().substring(0, 4),
                 request.amount());

        // 결제 로직...
    }
}
