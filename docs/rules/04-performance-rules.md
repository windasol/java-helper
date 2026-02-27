# 메모리/성능 분석 체크리스트

## 1. 불필요한 객체 생성

### 검사 항목
- [ ] 루프 내에서 불필요한 객체를 반복 생성하지 않는가?
- [ ] String 연결에 `+` 대신 `StringBuilder`를 사용하는가? (루프 내)
- [ ] 불필요한 Boxing/Unboxing이 발생하지 않는가?
- [ ] 정적 팩토리 메서드나 캐싱을 활용하는가?

### 위반 패턴
```java
// 위반 1: 루프 내 String 연결
String result = "";
for (String item : items) {
    result += item + ",";  // 매 반복마다 새 String 객체 생성
}

// 위반 2: 불필요한 Boxing
List<Integer> numbers = new ArrayList<>();
for (int i = 0; i < 10000; i++) {
    numbers.add(i);  // int → Integer 자동 Boxing
}

// 위반 3: 반복 컴파일되는 Pattern
for (String line : lines) {
    if (line.matches("\\d+")) {  // 매번 Pattern 컴파일
        process(line);
    }
}
```

### 개선 방향
```java
// 개선: StringBuilder 사용
StringBuilder sb = new StringBuilder();
for (String item : items) {
    sb.append(item).append(",");
}

// 개선: Pattern 재사용
private static final Pattern DIGIT_PATTERN = Pattern.compile("\\d+");
```

---

## 2. N+1 쿼리 문제

### 검사 항목
- [ ] 연관 관계 로딩 시 N+1 쿼리가 발생하지 않는가?
- [ ] `@EntityGraph`나 `JOIN FETCH`를 적절히 사용하는가?
- [ ] `@BatchSize` 또는 `default_batch_fetch_size`를 설정했는가?
- [ ] 루프 내에서 개별 DB 조회를 하지 않는가?

### 위반 패턴
```java
// 위반 1: N+1 쿼리
List<Order> orders = orderRepository.findAll();  // 1번 쿼리
for (Order order : orders) {
    order.getCustomer().getName();  // 주문 수만큼 추가 쿼리 (N번)
}

// 위반 2: 루프 내 개별 조회
for (Long userId : userIds) {
    User user = userRepository.findById(userId);  // N번 쿼리
    process(user);
}
```

### 개선 방향
```java
// 개선: Fetch Join
@Query("SELECT o FROM Order o JOIN FETCH o.customer")
List<Order> findAllWithCustomer();

// 개선: IN 절로 일괄 조회
List<User> users = userRepository.findAllById(userIds);  // 1번 쿼리
```

---

## 3. 자료구조 선택

### 검사 항목
- [ ] 사용 패턴에 맞는 자료구조를 선택했는가?
- [ ] 초기 용량(initial capacity)을 적절히 설정했는가?
- [ ] 불필요한 정렬, 동기화가 포함된 자료구조를 사용하지 않는가?

### 가이드
| 용도 | 권장 | 비권장 |
|------|------|--------|
| 순차 접근 + 끝에 추가 | `ArrayList` | `LinkedList` |
| 빈번한 중간 삽입/삭제 | `LinkedList` | `ArrayList` |
| 중복 제거 + 순서 무관 | `HashSet` | `ArrayList` + contains() |
| 중복 제거 + 순서 유지 | `LinkedHashSet` | `TreeSet` (불필요한 정렬) |
| Key-Value + 순서 무관 | `HashMap` | `TreeMap`, `Hashtable` |
| 동시성 환경 Map | `ConcurrentHashMap` | `Collections.synchronizedMap` |
| 큐 | `ArrayDeque` | `Stack`, `LinkedList` |

### 위반 패턴
```java
// 위반: 포함 여부 체크에 List 사용 (O(n) vs O(1))
List<String> blacklist = new ArrayList<>(Arrays.asList("a", "b", "c"));
if (blacklist.contains(value)) { ... }  // Set을 사용해야 O(1)

// 위반: 알려진 크기인데 초기 용량 미설정
List<UserDto> dtos = new ArrayList<>();  // 크기를 알면 초기 용량 설정
for (User user : users) {  // users.size()를 알고 있음
    dtos.add(toDto(user));
}
```

---

## 4. 메모리 누수 패턴

### 검사 항목
- [ ] static 컬렉션에 계속 추가만 하지 않는가?
- [ ] 이벤트 리스너/콜백을 등록 후 해제하는가?
- [ ] `ThreadLocal` 사용 후 `remove()`를 호출하는가?
- [ ] 내부 클래스가 외부 클래스 참조를 불필요하게 유지하지 않는가?
- [ ] 캐시에 만료 정책이 있는가?

### 위반 패턴
```java
// 위반 1: static 컬렉션 메모리 누수
private static final Map<String, Object> cache = new HashMap<>();
public void addToCache(String key, Object value) {
    cache.put(key, value);  // 제거 로직 없음 → 메모리 계속 증가
}

// 위반 2: ThreadLocal 미정리 (스레드 풀 환경에서 위험)
private static final ThreadLocal<User> currentUser = new ThreadLocal<>();
public void setUser(User user) {
    currentUser.set(user);  // remove() 호출 누락
}

// 위반 3: 익명 내부 클래스의 외부 참조
public Runnable createTask() {
    final byte[] largeData = loadLargeData();
    return new Runnable() {  // largeData 참조 유지 → GC 불가
        public void run() { process(); }  // largeData 사용 안하는데 참조 유지
    };
}
```

### 개선 방향
- 캐시: `Caffeine`, `Guava Cache` 등 만료 정책이 있는 캐시 사용
- ThreadLocal: `try-finally`에서 `remove()` 보장
- WeakReference: 필요시 약한 참조 활용

---

## 5. Connection / Resource 누수

### 검사 항목
- [ ] DB Connection을 반드시 반환하는가?
- [ ] HTTP Client 연결을 적절히 관리하는가?
- [ ] 파일 핸들, 소켓 등 OS 자원을 해제하는가?
- [ ] Connection Pool 설정이 적절한가?

### 위반 패턴
```java
// 위반: Connection 미반환
Connection conn = dataSource.getConnection();
PreparedStatement ps = conn.prepareStatement(sql);
ResultSet rs = ps.executeQuery();
// 예외 발생 시 conn이 반환되지 않음

// 위반: InputStream 미닫기
InputStream is = new FileInputStream(file);
byte[] data = is.readAllBytes();
// is.close() 누락
```

---

## 6. 불필요한 동기화

### 검사 항목
- [ ] 불필요한 `synchronized` 블록이 있지 않은가?
- [ ] `StringBuffer` 대신 `StringBuilder`를 사용하는가? (단일 스레드)
- [ ] `Vector` 대신 `ArrayList`를 사용하는가?
- [ ] `Hashtable` 대신 `HashMap` / `ConcurrentHashMap`을 사용하는가?

---

## 7. 비효율적 연산

### 검사 항목
- [ ] 반복 계산되는 값을 캐싱하는가?
- [ ] 불필요한 DB 조회를 반복하지 않는가?
- [ ] 대량 데이터 처리 시 페이징/배치를 사용하는가?
- [ ] 정렬이 DB에서 수행 가능한 경우 애플리케이션에서 하지 않는가?
- [ ] `Stream`에서 불필요한 중간 연산을 수행하지 않는가?

### 위반 패턴
```java
// 위반: 전체 데이터 로딩 후 필터링
List<Order> allOrders = orderRepository.findAll();  // 100만 건 전체 로딩
List<Order> filtered = allOrders.stream()
    .filter(o -> o.getStatus() == ACTIVE)
    .collect(toList());

// 개선: DB에서 필터링
List<Order> filtered = orderRepository.findByStatus(ACTIVE);

// 위반: 불필요한 toList() 중간 변환
list.stream()
    .map(this::transform)
    .collect(toList())  // 불필요한 중간 리스트
    .stream()
    .filter(this::isValid)
    .collect(toList());
```

---

## 8. JPA/Hibernate 성능

### 검사 항목
- [ ] `FetchType.EAGER`를 남용하지 않는가? (기본: LAZY 권장)
- [ ] 대량 업데이트 시 벌크 연산을 사용하는가?
- [ ] 읽기 전용 쿼리에 `@Transactional(readOnly = true)`를 사용하는가?
- [ ] DTO Projection을 활용하여 불필요한 필드 로딩을 줄이는가?
- [ ] 영속성 컨텍스트 크기가 과도하게 커지지 않는가?

### 위반 패턴
```java
// 위반: 모든 연관관계가 EAGER
@Entity
class Order {
    @ManyToOne(fetch = FetchType.EAGER)  // LAZY로 변경 권장
    private Customer customer;

    @OneToMany(fetch = FetchType.EAGER)  // LAZY로 변경 권장
    private List<OrderItem> items;
}

// 위반: 개별 업데이트 루프
for (Order order : orders) {
    order.setStatus(COMPLETED);
    orderRepository.save(order);  // N번 UPDATE
}
// 개선: @Modifying @Query 벌크 업데이트
```
