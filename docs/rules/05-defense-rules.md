# 에러 케이스 및 방어 로직 체크리스트

## 1. 예외 처리 전략

### 검사 항목
- [ ] 비즈니스 예외와 시스템 예외가 구분되어 있는가?
- [ ] 적절한 예외 계층 구조를 가지고 있는가?
- [ ] 빈 catch 블록이 없는가?
- [ ] 예외를 삼키지 않고 적절히 처리하거나 전파하는가?
- [ ] 예외 메시지에 디버깅에 유용한 정보가 포함되어 있는가?

### 위반 패턴
```java
// 위반 1: 빈 catch 블록 (예외 삼키기)
try {
    processOrder(order);
} catch (Exception e) {
    // 아무것도 하지 않음 - 에러가 사라짐
}

// 위반 2: 최상위 Exception 캐치
try {
    findUser(id);
} catch (Exception e) {  // 너무 넓은 범위
    log.error("에러 발생");
}

// 위반 3: 예외 원인 정보 손실
try {
    repository.save(entity);
} catch (DataAccessException e) {
    throw new ServiceException("저장 실패");  // 원인(e)이 전달되지 않음
}

// 위반 4: 예외를 로그만 찍고 계속 진행
try {
    sendNotification(user);
} catch (NotificationException e) {
    log.error("알림 실패", e);
    // 후속 처리가 필요한데 그냥 진행
}
```

### 개선 방향
```java
// 개선: 예외 계층 구조
public abstract class BusinessException extends RuntimeException {
    private final ErrorCode errorCode;
    protected BusinessException(ErrorCode code, String message) {
        super(message);
        this.errorCode = code;
    }
}

public class OrderNotFoundException extends BusinessException {
    public OrderNotFoundException(Long orderId) {
        super(ErrorCode.ORDER_NOT_FOUND,
              String.format("주문을 찾을 수 없습니다. orderId=%d", orderId));
    }
}

// 개선: 원인 체인 유지
catch (DataAccessException e) {
    throw new ServiceException("저장 실패", e);  // 원인 전달
}
```

---

## 2. 리소스 관리 (try-with-resources)

### 검사 항목
- [ ] `AutoCloseable` 리소스에 try-with-resources를 사용하는가?
- [ ] 중첩된 리소스도 올바르게 관리되는가?
- [ ] finally 블록에서 리소스를 닫을 때 null 체크를 하는가?
- [ ] Connection, Stream, Reader/Writer 등이 반드시 닫히는가?

### 위반 패턴
```java
// 위반: try-with-resources 미사용
FileInputStream fis = new FileInputStream(file);
BufferedReader reader = new BufferedReader(new InputStreamReader(fis));
String line = reader.readLine();
// reader.close() 누락 - 예외 발생 시 리소스 누수

// 위반: finally에서도 예외 가능
Connection conn = null;
try {
    conn = dataSource.getConnection();
    // ...
} finally {
    conn.close();  // conn이 null이면 NPE
}
```

### 개선 방향
```java
// 개선: try-with-resources
try (var conn = dataSource.getConnection();
     var ps = conn.prepareStatement(sql);
     var rs = ps.executeQuery()) {
    while (rs.next()) {
        process(rs);
    }
}  // 자동으로 역순 close
```

---

## 3. 입력 검증 (Input Validation)

### 검사 항목
- [ ] 외부 입력(HTTP 요청, 파일, 외부 API)을 검증하는가?
- [ ] Bean Validation (`@Valid`, `@NotNull`, `@Size` 등)을 활용하는가?
- [ ] SQL Injection 방지를 위해 PreparedStatement를 사용하는가?
- [ ] XSS 방지를 위해 출력 인코딩을 하는가?
- [ ] 파일 업로드 시 확장자, 크기, 내용을 검증하는가?

### 위반 패턴
```java
// 위반 1: SQL Injection 취약
String sql = "SELECT * FROM users WHERE name = '" + userName + "'";
statement.executeQuery(sql);

// 위반 2: 입력값 미검증
@PostMapping("/orders")
public Order createOrder(@RequestBody OrderRequest request) {
    return orderService.create(request);  // request 필드 검증 없음
}

// 위반 3: Path Traversal 취약
String filePath = "/uploads/" + request.getFileName();
Files.readAllBytes(Path.of(filePath));  // "../../../etc/passwd" 가능
```

### 개선 방향
```java
// 개선: Bean Validation 적용
@PostMapping("/orders")
public Order createOrder(@Valid @RequestBody OrderRequest request) {
    return orderService.create(request);
}

public record OrderRequest(
    @NotNull @Positive Long productId,
    @Min(1) @Max(999) int quantity,
    @NotBlank @Size(max = 200) String shippingAddress
) {}
```

---

## 4. @Transactional 관리

### 검사 항목
- [ ] 데이터 변경 로직에 `@Transactional`이 적용되어 있는가?
- [ ] 읽기 전용 조회에 `@Transactional(readOnly = true)`를 사용하는가?
- [ ] 트랜잭션 전파(propagation) 설정이 적절한가?
- [ ] checked exception에서도 롤백이 필요한 경우 `rollbackFor`를 설정했는가?
- [ ] self-invocation 문제를 인지하고 있는가?

### 위반 패턴
```java
// 위반 1: @Transactional 누락
public void transferMoney(Long from, Long to, BigDecimal amount) {
    accountRepository.withdraw(from, amount);
    // 여기서 예외 발생 시 출금만 되고 입금은 안됨
    accountRepository.deposit(to, amount);
}

// 위반 2: self-invocation (프록시 우회)
public class OrderService {
    public void processOrders(List<Order> orders) {
        for (Order order : orders) {
            processSingle(order);  // 같은 클래스 내 호출 → @Transactional 무시
        }
    }

    @Transactional
    public void processSingle(Order order) { ... }
}

// 위반 3: checked exception 롤백 안됨
@Transactional  // 기본: unchecked exception만 롤백
public void process() throws BusinessCheckedException {
    // BusinessCheckedException 발생 시 롤백 안됨
}
```

### 개선 방향
```java
@Transactional(rollbackFor = Exception.class)
public void transferMoney(Long from, Long to, BigDecimal amount) {
    accountRepository.withdraw(from, amount);
    accountRepository.deposit(to, amount);
}
```

---

## 5. null 안전 / Optional 사용

### 검사 항목
- [ ] `Optional`을 반환 타입으로 적절히 사용하는가?
- [ ] `Optional`을 필드 타입이나 파라미터로 사용하지 않는가?
- [ ] `Optional.get()`을 검증 없이 호출하지 않는가?
- [ ] `orElse()` vs `orElseGet()` 차이를 인지하고 사용하는가?

### 위반 패턴
```java
// 위반 1: Optional.get() 직접 호출
Optional<User> user = repository.findById(id);
User found = user.get();  // 값이 없으면 NoSuchElementException

// 위반 2: Optional을 필드로 사용 (직렬화 불가)
class Order {
    private Optional<String> memo;  // 잘못된 사용
}

// 위반 3: orElse()에 비용이 큰 연산
userOpt.orElse(createDefaultUser());  // 값이 있어도 항상 실행됨
```

### 개선 방향
```java
// 개선: orElseThrow, map 활용
User user = repository.findById(id)
    .orElseThrow(() -> new UserNotFoundException(id));

String userName = repository.findById(id)
    .map(User::getName)
    .orElse("Unknown");

// orElseGet: Lazy 평가
userOpt.orElseGet(() -> createDefaultUser());  // 필요할 때만 실행
```

---

## 6. 불변 객체 설계

### 검사 항목
- [ ] DTO, Value Object가 불변으로 설계되어 있는가?
- [ ] setter 대신 생성자/빌더를 통한 초기화를 사용하는가?
- [ ] 컬렉션 필드에 방어적 복사를 사용하는가?
- [ ] Java Record를 활용할 수 있는가?

### 위반 패턴
```java
// 위반: 가변 DTO
public class OrderResponse {
    private String orderId;
    private List<ItemDto> items;
    // getter/setter 모두 존재 → 외부에서 상태 변경 가능

    public List<ItemDto> getItems() {
        return items;  // 내부 리스트가 외부에 노출 → 변경 가능
    }
}
```

### 개선 방향
```java
// 개선: Record + 방어적 복사
public record OrderResponse(
    String orderId,
    List<ItemDto> items
) {
    public OrderResponse {
        items = List.copyOf(items);  // 방어적 복사 (불변 리스트)
    }
}
```

---

## 7. 경계값 / 엣지 케이스

### 검사 항목
- [ ] 빈 컬렉션 입력을 처리하는가?
- [ ] 0, 음수, 최대값 등 경계값을 고려하는가?
- [ ] 빈 문자열과 null을 구분하여 처리하는가?
- [ ] BigDecimal 연산에서 scale, RoundingMode를 지정하는가?
- [ ] 정수 오버플로우 가능성을 고려하는가?

### 위반 패턴
```java
// 위반: BigDecimal 나눗셈에서 scale 미지정
BigDecimal result = total.divide(count);  // ArithmeticException 가능 (무한소수)

// 위반: 정수 오버플로우 미고려
int total = price * quantity;  // int 범위 초과 가능

// 위반: 빈 리스트 미고려
double average = sum / list.size();  // size가 0이면 ArithmeticException
```

---

## 8. 로깅 전략

### 검사 항목
- [ ] 적절한 로그 레벨을 사용하는가? (ERROR/WARN/INFO/DEBUG)
- [ ] 민감 정보(비밀번호, 카드번호, 개인정보)를 로그에 남기지 않는가?
- [ ] 예외 로깅 시 스택 트레이스를 포함하는가?
- [ ] 로그에 추적 가능한 식별자(요청 ID, 사용자 ID)가 포함되어 있는가?

### 위반 패턴
```java
// 위반: 민감 정보 로깅
log.info("사용자 로그인: email={}, password={}", email, password);

// 위반: 스택 트레이스 누락
catch (Exception e) {
    log.error("에러 발생: " + e.getMessage());  // 스택 트레이스 없음
}

// 위반: 잘못된 로그 레벨
log.error("사용자 조회 완료");  // 정상 동작인데 ERROR 레벨
```
