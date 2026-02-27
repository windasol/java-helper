# 논리적 결함 분석 체크리스트

## 1. Null 안전성

### 검사 항목
- [ ] 메서드 반환값이 null일 수 있는 경우 `Optional`을 사용하는가?
- [ ] 외부 입력(파라미터, API 응답, DB 조회 결과)에 대해 null 체크를 하는가?
- [ ] `Optional`을 올바르게 사용하는가? (필드 타입으로 사용하지 않는가?)
- [ ] `@NonNull`, `@Nullable` 어노테이션을 활용하는가?

### 위반 패턴
```java
// 위반 1: null 체크 없이 사용
User user = userRepository.findById(id);
String name = user.getName();  // NPE 가능

// 위반 2: Optional 오용
Optional<User> user = findUser();
user.get();  // NoSuchElementException 가능

// 위반 3: 컬렉션 null 반환
public List<Order> getOrders() {
    if (noOrders) return null;  // 빈 리스트를 반환해야 함
}
```

### 개선 방향
- `Optional.orElseThrow()`, `Optional.map()` 체이닝 활용
- 컬렉션은 null 대신 빈 컬렉션 반환 (`Collections.emptyList()`)
- `Objects.requireNonNull()` 사용

---

## 2. 경계값 오류 (Off-by-One)

### 검사 항목
- [ ] 반복문 경계 조건이 올바른가? (`<` vs `<=`, `>` vs `>=`)
- [ ] 배열/리스트 인덱스 접근이 범위를 벗어나지 않는가?
- [ ] substring, subList 등의 범위 지정이 정확한가?
- [ ] 페이징 처리에서 offset/limit 계산이 올바른가?

### 위반 패턴
```java
// 위반: 마지막 요소 접근 오류
for (int i = 0; i <= list.size(); i++) {  // <= 이면 IndexOutOfBoundsException
    list.get(i);
}

// 위반: 빈 리스트에서 첫 요소 접근
return orders.get(0);  // 빈 리스트면 예외
```

---

## 3. 동시성 이슈

### 검사 항목
- [ ] 공유 가변 상태에 대한 동기화가 적절한가?
- [ ] `@Transactional` 격리 수준이 적절한가?
- [ ] 낙관적 잠금(Optimistic Locking)이 필요한 곳에 `@Version`이 있는가?
- [ ] 비원자적 연산(check-then-act)이 경쟁 조건에 노출되지 않는가?
- [ ] `ConcurrentHashMap` 등 스레드 안전 자료구조를 사용하는가?

### 위반 패턴
```java
// 위반: 비원자적 연산 (check-then-act)
if (!repository.existsById(id)) {
    repository.save(entity);  // 동시에 두 스레드가 실행하면 중복 저장
}

// 위반: 동시 수정 미고려
Order order = orderRepository.findById(id);
order.updateQuantity(newQty);
orderRepository.save(order);  // 다른 스레드가 중간에 수정했을 수 있음

// 위반: HashMap을 멀티스레드 환경에서 사용
private Map<String, Object> cache = new HashMap<>();  // 스레드 안전하지 않음
```

### 개선 방향
- DB 레벨: `@Version`을 통한 낙관적 잠금, `SELECT ... FOR UPDATE` 비관적 잠금
- 애플리케이션 레벨: `synchronized`, `ReentrantLock`, `AtomicReference`
- 분산 환경: Redis 기반 분산 락

---

## 4. 조건문 논리 오류

### 검사 항목
- [ ] `&&`와 `||`의 사용이 의도와 일치하는가?
- [ ] 부정 조건(`!`)이 올바르게 적용되었는가?
- [ ] 드 모르간 법칙이 올바르게 적용되었는가?
- [ ] 조건문의 순서가 Short-circuit evaluation을 고려하는가?
- [ ] equals 비교에서 null-safe한 순서인가?

### 위반 패턴
```java
// 위반: 논리 연산자 혼동
if (status != ACTIVE || status != PENDING) {  // 항상 true (의도: &&)
    throw new IllegalStateException();
}

// 위반: null-safe 하지 않은 비교
if (user.getRole().equals("ADMIN")) {  // getRole()이 null이면 NPE
    // "ADMIN".equals(user.getRole()) 이 안전
}

// 위반: 조건 누락
if (age >= 19) {
    // 성인 처리
} else if (age >= 14) {
    // 청소년 처리
}
// age < 14 인 경우가 처리되지 않음
```

---

## 5. equals/hashCode 계약

### 검사 항목
- [ ] `equals()`를 오버라이드하면 `hashCode()`도 오버라이드했는가?
- [ ] `equals()`가 반사성, 대칭성, 추이성, 일관성을 만족하는가?
- [ ] 가변 필드를 `hashCode()` 계산에 사용하지 않는가?
- [ ] JPA Entity에서 ID 기반 equals를 올바르게 구현했는가?

### 위반 패턴
```java
// 위반: equals만 오버라이드, hashCode 누락
// → HashSet, HashMap에서 예상과 다르게 동작

// 위반: JPA Entity에서 모든 필드로 equals 구현
// → 영속 상태에 따라 동등성이 달라짐
```

---

## 6. 타입 안전성

### 검사 항목
- [ ] Raw Type 제네릭을 사용하지 않는가? (`List` 대신 `List<User>`)
- [ ] 안전하지 않은 캐스팅이 없는가?
- [ ] Enum을 사용할 수 있는 곳에 String/int 상수를 사용하지 않는가?
- [ ] `instanceof` 체크 없이 다운캐스팅하지 않는가?

### 위반 패턴
```java
// 위반: Raw Type
List orders = orderRepository.findAll();

// 위반: 안전하지 않은 캐스팅
Object result = cache.get(key);
User user = (User) result;  // ClassCastException 가능
```

---

## 7. Stream API 오용

### 검사 항목
- [ ] Stream 내에서 외부 상태를 변경하지 않는가? (side effect)
- [ ] `findFirst()`/`findAny()` 결과를 안전하게 처리하는가?
- [ ] 무한 Stream에 `limit()`이 있는가?
- [ ] `collect()` 결과가 변경 불가능한 경우를 인지하는가?

### 위반 패턴
```java
// 위반: Stream 내부에서 외부 상태 변경
List<String> results = new ArrayList<>();
stream.forEach(item -> results.add(item.getName()));  // collect 사용해야 함

// 위반: parallel stream 오용
list.parallelStream()
    .forEach(item -> sharedList.add(item));  // ConcurrentModificationException
```

---

## 8. 무한 루프 / 재귀

### 검사 항목
- [ ] 반복문에 종료 조건이 명확한가?
- [ ] 재귀 호출에 기저 조건(base case)이 있는가?
- [ ] 재귀 깊이가 스택 오버플로우를 일으킬 가능성은 없는가?
- [ ] while(true) 사용 시 break 조건이 반드시 도달 가능한가?

---

## 9. 날짜/시간 처리

### 검사 항목
- [ ] `java.time` API (LocalDateTime, ZonedDateTime)를 사용하는가?
- [ ] 시간대(TimeZone)를 올바르게 고려하는가?
- [ ] `Date`, `Calendar` 레거시 API를 사용하지 않는가?
- [ ] 날짜 비교에서 경계값(자정, 월말, 윤년)을 고려하는가?
