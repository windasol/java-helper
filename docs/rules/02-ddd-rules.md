# DDD (Domain-Driven Design) 분석 체크리스트

## 1. Entity vs Value Object 구분

### 검사 항목
- [ ] Entity에 고유 식별자(ID)가 있는가?
- [ ] Value Object가 불변(immutable)으로 설계되었는가?
- [ ] Value Object에 equals/hashCode가 속성 기반으로 구현되었는가?
- [ ] Entity에 비즈니스 의미 없는 setter가 노출되지 않았는가?

### 위반 패턴
1. **모든 것이 Entity**: 주소, 금액 등 Value Object로 적합한 객체를 Entity로 만듦
2. **가변 Value Object**: setter가 있는 Value Object
3. **식별자 없는 Entity**: ID 없이 모든 필드로 동등성 판단

### 개선 방향
```java
// Value Object 예시 - 불변, 속성 기반 동등성
public record Money(BigDecimal amount, Currency currency) {
    public Money add(Money other) {
        if (!this.currency.equals(other.currency)) {
            throw new IllegalArgumentException("통화가 다릅니다");
        }
        return new Money(this.amount.add(other.amount), this.currency);
    }
}
```

---

## 2. Aggregate Root 설계

### 검사 항목
- [ ] Aggregate Root를 통해서만 내부 Entity에 접근하는가?
- [ ] Aggregate 경계가 트랜잭션 일관성 범위와 일치하는가?
- [ ] Aggregate가 너무 크지 않은가? (작은 Aggregate 원칙)
- [ ] 다른 Aggregate를 ID로만 참조하는가? (직접 객체 참조 금지)

### 위반 패턴
1. **Aggregate 관통 접근**: `order.getOrderItems().get(0).setQuantity(5)` - 내부 Entity를 직접 조작
2. **거대 Aggregate**: 하나의 Aggregate에 너무 많은 Entity를 포함
3. **Aggregate 간 직접 참조**: `Order`가 `User` 객체를 직접 참조 (ID 대신)
4. **불변식 미보장**: Aggregate Root를 거치지 않는 상태 변경

### 개선 방향
```java
// Aggregate Root가 내부 Entity 조작을 캡슐화
public class Order {
    private List<OrderItem> items;

    public void changeItemQuantity(Long itemId, int quantity) {
        OrderItem item = findItem(itemId);
        item.changeQuantity(quantity);  // Aggregate Root를 통한 접근
        this.recalculateTotal();        // 불변식 유지
    }
}
```

---

## 3. Repository 패턴

### 검사 항목
- [ ] Repository가 Aggregate Root 단위로 존재하는가?
- [ ] Repository 인터페이스가 도메인 계층에 위치하는가?
- [ ] Repository에 비즈니스 로직이 포함되어 있지 않은가?
- [ ] 복잡한 쿼리가 Repository 구현체에 캡슐화되어 있는가?

### 위반 패턴
1. **Entity마다 Repository**: Aggregate 내부 Entity에 별도 Repository 생성
2. **Repository에 비즈니스 로직**: Repository 안에서 데이터 가공, 계산 수행
3. **도메인 로직 누출**: Service에서 여러 Repository를 조합하여 도메인 규칙 구현
4. **직접 SQL/JPQL 노출**: 도메인 계층에서 쿼리 기술에 의존

### 개선 방향
- Repository 인터페이스는 도메인 계층에, 구현체는 인프라 계층에 배치
- 도메인 용어를 사용하는 메서드명: `findActiveOrdersByCustomer()` (O) vs `findByStatusAndUserId()` (X)

---

## 4. Domain Service vs Application Service

### 검사 항목
- [ ] Application Service가 얇은 레이어로 유지되는가? (조정/조합만 담당)
- [ ] 도메인 로직이 Application Service에 누출되지 않았는가?
- [ ] Domain Service가 여러 Aggregate를 조율하는 로직만 담고 있는가?
- [ ] Entity/Value Object가 자체적으로 수행할 수 있는 로직이 Service에 있지 않은가?

### 위반 패턴
1. **Anemic Domain Model (빈약한 도메인 모델)**:
   ```java
   // 위반: 도메인 객체는 데이터만, 로직은 Service에
   class Order {
       private BigDecimal totalAmount;
       // getter/setter만 존재
   }

   class OrderService {
       // 도메인 로직이 Service에 있음
       public void applyDiscount(Order order, BigDecimal rate) {
           BigDecimal discounted = order.getTotalAmount()
               .multiply(BigDecimal.ONE.subtract(rate));
           order.setTotalAmount(discounted);
       }
   }
   ```
2. **뚱뚱한 Application Service**: 트랜잭션 관리 + 비즈니스 로직 + 이벤트 발행이 모두 Service에
3. **Domain Service에 인프라 의존**: Domain Service가 외부 API 호출, 파일 I/O 수행

### 개선 방향
```java
// 풍부한 도메인 모델 - 로직이 Entity 안에
class Order {
    public void applyDiscount(DiscountRate rate) {
        this.totalAmount = rate.applyTo(this.totalAmount);
        this.addEvent(new DiscountAppliedEvent(this.id, rate));
    }
}
```

---

## 5. Bounded Context

### 검사 항목
- [ ] 각 모듈/패키지가 명확한 Bounded Context를 나타내는가?
- [ ] Context 간 의존성 방향이 명확한가?
- [ ] 동일한 개념이 다른 Context에서 다른 모델로 표현되는가?
- [ ] Anti-Corruption Layer가 외부 시스템과의 경계에 있는가?

### 위반 패턴
1. **Context 경계 없음**: 모든 도메인 객체가 하나의 패키지에 혼재
2. **공유 커널 남용**: 여러 Context가 같은 Entity 클래스를 공유
3. **양방향 의존**: Context A → B, B → A 순환 의존
4. **외부 모델 직접 사용**: 외부 API 응답 DTO를 도메인 내부에서 직접 사용

### 개선 방향
- 패키지 구조로 Context 경계 표현: `com.example.order`, `com.example.payment`
- Context 간 통신은 이벤트 또는 인터페이스 기반
- Anti-Corruption Layer로 외부 모델을 내부 모델로 변환

---

## 6. 도메인 이벤트

### 검사 항목
- [ ] 중요한 도메인 상태 변경에 이벤트가 발행되는가?
- [ ] 이벤트가 과거형으로 명명되어 있는가? (e.g., `OrderPlacedEvent`)
- [ ] 이벤트 핸들러가 트랜잭션 경계를 인식하고 있는가?
- [ ] 이벤트에 충분한 정보가 포함되어 있는가?

### 위반 패턴
1. **직접 호출 의존**: 주문 완료 시 Service에서 재고, 알림, 포인트를 직접 호출
2. **이벤트 미사용**: 관련 후속 처리가 모두 하나의 메서드에 절차적으로 나열
3. **불완전 이벤트**: 이벤트에 필요한 정보가 부족하여 핸들러가 다시 DB 조회

---

## 7. 계층 구조 (Layered Architecture)

### 검사 항목
- [ ] Presentation → Application → Domain → Infrastructure 방향 의존인가?
- [ ] 도메인 계층이 외부 기술(Spring, JPA 등)에 의존하지 않는가?
- [ ] DTO와 도메인 객체가 분리되어 있는가?
- [ ] Controller에 비즈니스 로직이 없는가?

### 패키지 구조 권장
```
com.example.order/
├── presentation/      # Controller, Request/Response DTO
├── application/       # Application Service, Command/Query
├── domain/           # Entity, Value Object, Repository Interface, Domain Service
│   ├── model/
│   ├── repository/
│   └── service/
└── infrastructure/    # Repository 구현체, 외부 API Client, Config
```
