# SOLID 원칙 분석 체크리스트

## S - Single Responsibility Principle (단일 책임 원칙)

### 검사 항목
- [ ] 클래스가 하나의 명확한 책임만 갖고 있는가?
- [ ] 클래스 이름이 책임을 정확히 반영하는가?
- [ ] 메서드가 하나의 작업만 수행하는가?
- [ ] 변경의 이유가 하나뿐인가? (클래스를 수정해야 하는 이유가 2개 이상이면 위반)

### 위반 패턴
1. **God Class**: 수백 줄 이상의 클래스, 10개 이상의 필드, 너무 많은 메서드
2. **혼합 책임**: 비즈니스 로직 + 데이터 접근 + 포맷팅이 한 클래스에 혼재
3. **유틸리티 남용**: `XxxUtil`, `XxxHelper`에 무관한 메서드들이 모여있음
4. **서비스 비대화**: Service 클래스에 검증, 변환, 알림, 로깅 로직이 모두 포함

### 개선 방향
- 책임별로 클래스 분리 (e.g., `OrderService` → `OrderValidator`, `OrderCalculator`, `OrderNotifier`)
- 메서드 추출: 하나의 긴 메서드를 의미 단위로 분리
- Facade 패턴 활용: 여러 서비스를 조합하는 상위 레이어 도입

---

## O - Open/Closed Principle (개방-폐쇄 원칙)

### 검사 항목
- [ ] 새로운 요구사항 추가 시 기존 코드를 수정하지 않고 확장할 수 있는가?
- [ ] 전략 패턴, 템플릿 메서드 패턴 등을 통해 확장 포인트가 마련되어 있는가?
- [ ] if-else/switch 체인이 타입 분기에 사용되고 있지 않은가?

### 위반 패턴
1. **타입 분기 switch문**:
   ```java
   // 위반: 새 타입 추가마다 수정 필요
   switch (paymentType) {
       case CARD: processCard(); break;
       case CASH: processCash(); break;
       // 새 결제수단 추가 시 여기를 수정해야 함
   }
   ```
2. **instanceof 체인**: 여러 타입을 instanceof로 분기
3. **하드코딩된 조건문**: 비즈니스 규칙이 if-else로 나열

### 개선 방향
- 전략 패턴(Strategy Pattern): 인터페이스 + 구현체로 분리
- Map 기반 디스패치: `Map<PaymentType, PaymentProcessor>`
- Spring의 `@Qualifier` 또는 `List<Interface>` 주입 활용
- Enum에 동작 위임: `PaymentType.process()`

---

## L - Liskov Substitution Principle (리스코프 치환 원칙)

### 검사 항목
- [ ] 자식 클래스가 부모 클래스를 완전히 대체할 수 있는가?
- [ ] 오버라이드된 메서드가 부모의 계약(사전/사후 조건)을 위반하지 않는가?
- [ ] 자식 클래스에서 `UnsupportedOperationException`을 던지지 않는가?
- [ ] 부모 타입으로 사용될 때 예상치 못한 동작을 하지 않는가?

### 위반 패턴
1. **빈 구현 / 예외 던지기**:
   ```java
   // 위반: 부모 계약을 위반
   @Override
   public void save(Entity entity) {
       throw new UnsupportedOperationException("읽기 전용입니다");
   }
   ```
2. **사전 조건 강화**: 부모보다 더 엄격한 입력 검증
3. **사후 조건 약화**: 부모가 보장하는 것보다 약한 결과 반환
4. **상속 오용**: is-a 관계가 아닌데 상속 사용 (e.g., Stack extends Vector)

### 개선 방향
- 상속보다 컴포지션 우선 (Composition over Inheritance)
- 인터페이스 분리를 통해 필요한 계약만 구현
- 추상 클래스의 계약을 명확히 문서화

---

## I - Interface Segregation Principle (인터페이스 분리 원칙)

### 검사 항목
- [ ] 인터페이스가 클라이언트에게 불필요한 메서드를 강제하지 않는가?
- [ ] 하나의 인터페이스에 너무 많은 메서드가 정의되어 있지 않은가?
- [ ] 구현 클래스에서 빈 구현이나 예외만 던지는 메서드가 없는가?

### 위반 패턴
1. **뚱뚱한 인터페이스**:
   ```java
   // 위반: CRUD + 검색 + 통계가 하나의 인터페이스에
   interface UserRepository {
       User save(User user);
       void delete(Long id);
       User findById(Long id);
       List<User> search(String keyword);
       UserStatistics getStatistics();
       void exportToExcel();
   }
   ```
2. **마커 인터페이스 남용**: 메서드 없는 인터페이스로 타입 체크
3. **범용 인터페이스**: 모든 기능을 하나의 인터페이스에 집약

### 개선 방향
- 역할별 인터페이스 분리 (`Readable`, `Writable`, `Searchable`)
- CQRS 패턴: 읽기와 쓰기 인터페이스 분리
- 클라이언트 관점에서 필요한 메서드만 노출

---

## D - Dependency Inversion Principle (의존성 역전 원칙)

### 검사 항목
- [ ] 고수준 모듈이 저수준 모듈에 직접 의존하지 않는가?
- [ ] 구체 클래스 대신 인터페이스/추상 클래스에 의존하는가?
- [ ] new 키워드로 의존성을 직접 생성하지 않는가? (DI 프레임워크 활용)
- [ ] 외부 라이브러리에 직접 의존하지 않고 추상화 계층이 있는가?

### 위반 패턴
1. **구체 클래스 직접 의존**:
   ```java
   // 위반: 구체 클래스에 직접 의존
   class OrderService {
       private MySQLOrderRepository repository = new MySQLOrderRepository();
   }
   ```
2. **서비스 간 직접 참조**: Service가 다른 Service의 구체 타입에 의존
3. **외부 라이브러리 직접 사용**: 도메인 코드에서 특정 라이브러리 API를 직접 호출

### 개선 방향
- 생성자 주입(Constructor Injection) 사용
- 인터페이스를 통한 의존성 정의
- Spring `@Autowired` 보다 생성자 주입 권장
- 외부 라이브러리는 Adapter/Wrapper로 감싸기
