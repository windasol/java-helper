/**
 * 리팩토링 전 원본 코드
 * 주요 문제점:
 * 1. [CRITICAL] 라디오 변경 시 initalCondition이 갱신되지 않아 월대여료가 바뀌지 않음
 * 2. [MAJOR] URL 파라미터 null 미처리 → TypeError 발생
 * 3. [MAJOR] parseInitialConditionFromUrl() 실패 시 undefined 반환 → 후속 코드 전부 에러
 * 4. [MAJOR] innerHTML에 서버 데이터 직접 삽입 → XSS 취약점
 * 5. [MINOR] 오타: initalCondition → initialCondition
 * 6. [MINOR] estimates 선형 검색 반복 → Map 인덱싱으로 O(1) 개선 가능
 */
class NaverEstimate extends TargetExtractor {

    static CONTRACT_PERIOD = {
        THIRTY_SIX:  { code: "36", description: "36개월" },
        FORTY_EIGHT: { code: "48", description: "48개월" },
        SIXTY:       { code: "60", description: "60개월" }
    };

    static MILEAGE = {
        KM_15000: { code: "15", description: "1.5만Km" },
        KM_20000: { code: "20", description: "2만Km" }
    };

    static PREPAYMENT_RATE = {
        ZERO:   { code: "00", description: "0%" },
        THIRTY: { code: "30", description: "30%" }
    };

    constructor(platform, service, marketing, viewResponse, $naverEstimateView) {
        super(platform, service, marketing);

        this.model = viewResponse.model;
        this.estimates = viewResponse.estimates;
        this.$naverEstimateView = $naverEstimateView;

        this.initalCondition = this.#parseInitialConditionFromUrl();
    }

    init() {
        this.$naverEstimateView.innerHTML = this.#draw();
        this.#bindEvents();
    }

    #parseInitialConditionFromUrl() {
        const urlParam = new URLSearchParams(window.location.search);
        const dealNo = urlParam.get('dealNo');

        const parts = dealNo.split("_");
        if (parts.length < 4) {
            alert('유효하지 않은 견적 번호 입니다.');
            return;
        }

        return {
            contractPeriod: parts[1],
            mileage: parts[2],
            paymentRate: parts[3]
        };
    }

    #draw() {
        return `
            ${this.#drawModel()}
            ${this.#drawCondition()}
        `;
    }

    #drawModel() {
        const price = Number(this.model.carPrice).toLocaleString();
        return `
            <div class="model-info">
                <div class="model-name">${this.model.modelName}</div>
                <div class="model-code">${price}원</div>
            </div>
        `;
    }

    #drawCondition() {
        return `
            <div class="condition-group">
                <div class="condition-item">
                    <span class="condition-label">이용기간</span>
                    <ul class="condition-options">
                        ${this.#drawRadioGroup('contractPeriod', NaverEstimate.CONTRACT_PERIOD, this.initalCondition.contractPeriod)}
                    </ul>
                </div>
                <div class="condition-item">
                    <span class="condition-label">연간주행거리</span>
                    <ul class="condition-options">
                        ${this.#drawRadioGroup('mileage', NaverEstimate.MILEAGE, this.initalCondition.mileage)}
                    </ul>
                </div>
                <div class="condition-item">
                    <span class="condition-label">선납금</span>
                    <ul class="condition-options">
                        ${this.#drawRadioGroup('paymentRate', NaverEstimate.PREPAYMENT_RATE, this.initalCondition.paymentRate)}
                    </ul>
                </div>
            </div>
            <div class="rent-fee">
                월대여료 <strong id="monthlyFee">${this.#calculateMonthlyFee()}</strong>원
            </div>
        `;
    }

    #drawRadioGroup(groupName, options, selectedCode) {
        return Object.values(options).map(option => {
            const id = `${groupName}_${option.code}`;
            const checked = option.code === selectedCode ? 'checked' : '';

            return `
                <li>
                    <label for="${id}">
                        <input type="radio" id="${id}" name="${groupName}" value="${option.code}" ${checked}>
                        <span>${option.description}</span>
                    </label>
                </li>
            `;
        }).join('');
    }

    #calculateMonthlyFee() {
        const { contractPeriod, mileage, paymentRate } = this.initalCondition;

        const estimate = this.estimates.find(e => e.contractPeriod === contractPeriod
                                                 && e.mileage === mileage
                                                 && e.paymentRate === paymentRate);

        return estimate ? Number(estimate.monthlyFee).toLocaleString() : 0;
    }

    #bindEvents() {
        this.$naverEstimateView.addEventListener('change', (e) => {
            const radio = e.target;
            if (radio.type !== 'radio') {
                return;
            }

            const $monthlyFee = this.$naverEstimateView.querySelector('#monthlyFee');
            if ($monthlyFee) {
                $monthlyFee.textContent = this.#calculateMonthlyFee();
            }
        });
    }
}
