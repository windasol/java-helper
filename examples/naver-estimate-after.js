/**
 * 리팩토링 후 코드
 *
 * 개선사항:
 * 1. [CRITICAL FIX] 라디오 변경 시 현재 선택된 값을 DOM에서 읽어 월대여료를 정확히 계산
 * 2. [MAJOR FIX] URL 파라미터 null 방어 처리 + 유효성 검증 강화
 * 3. [MAJOR FIX] XSS 방지를 위한 HTML 이스케이프 처리
 * 4. [MAJOR FIX] 견적 미발견 시 사용자에게 명확한 피드백 제공
 * 5. [MINOR FIX] 오타 수정: initalCondition → initialCondition
 * 6. [MINOR FIX] estimates를 Map으로 인덱싱하여 O(1) 조회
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
        this.$naverEstimateView = $naverEstimateView;

        // estimates를 Map으로 인덱싱하여 O(1) 조회
        this.estimateMap = this.#buildEstimateMap(viewResponse.estimates);

        this.initialCondition = this.#parseInitialConditionFromUrl();
    }

    init() {
        if (!this.initialCondition) {
            return;
        }

        this.$naverEstimateView.innerHTML = this.#draw();
        this.#bindEvents();
    }

    // --- URL 파싱 ---

    #parseInitialConditionFromUrl() {
        const urlParam = new URLSearchParams(window.location.search);
        const dealNo = urlParam.get('dealNo');

        if (!dealNo) {
            alert('견적 번호가 존재하지 않습니다.');
            return null;
        }

        const parts = dealNo.split("_");
        if (parts.length < 4) {
            alert('유효하지 않은 견적 번호입니다.');
            return null;
        }

        return {
            contractPeriod: parts[1],
            mileage: parts[2],
            paymentRate: parts[3]
        };
    }

    // --- Estimate 조회 ---

    #buildEstimateMap(estimates) {
        const map = new Map();
        for (const estimate of estimates) {
            const key = this.#estimateKey(estimate.contractPeriod, estimate.mileage, estimate.paymentRate);
            map.set(key, estimate);
        }
        return map;
    }

    #estimateKey(contractPeriod, mileage, paymentRate) {
        return `${contractPeriod}_${mileage}_${paymentRate}`;
    }

    #findEstimate(contractPeriod, mileage, paymentRate) {
        return this.estimateMap.get(this.#estimateKey(contractPeriod, mileage, paymentRate));
    }

    // --- 현재 선택 조건 조회 ---

    #getSelectedCondition() {
        const getValue = (name) => {
            const checked = this.$naverEstimateView.querySelector(`input[name="${name}"]:checked`);
            return checked ? checked.value : null;
        };

        return {
            contractPeriod: getValue('contractPeriod') ?? this.initialCondition.contractPeriod,
            mileage: getValue('mileage') ?? this.initialCondition.mileage,
            paymentRate: getValue('paymentRate') ?? this.initialCondition.paymentRate
        };
    }

    // --- 월대여료 계산 ---

    #calculateMonthlyFee() {
        const { contractPeriod, mileage, paymentRate } = this.#getSelectedCondition();
        const estimate = this.#findEstimate(contractPeriod, mileage, paymentRate);

        return estimate
            ? Number(estimate.monthlyFee).toLocaleString()
            : '-';
    }

    // --- HTML 렌더링 ---

    #escapeHtml(str) {
        const div = document.createElement('div');
        div.textContent = str;
        return div.innerHTML;
    }

    #draw() {
        return `
            ${this.#drawModel()}
            ${this.#drawCondition()}
        `;
    }

    #drawModel() {
        const name = this.#escapeHtml(this.model.modelName);
        const price = Number(this.model.carPrice).toLocaleString();
        return `
            <div class="model-info">
                <div class="model-name">${name}</div>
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
                        ${this.#drawRadioGroup('contractPeriod', NaverEstimate.CONTRACT_PERIOD, this.initialCondition.contractPeriod)}
                    </ul>
                </div>
                <div class="condition-item">
                    <span class="condition-label">연간주행거리</span>
                    <ul class="condition-options">
                        ${this.#drawRadioGroup('mileage', NaverEstimate.MILEAGE, this.initialCondition.mileage)}
                    </ul>
                </div>
                <div class="condition-item">
                    <span class="condition-label">선납금</span>
                    <ul class="condition-options">
                        ${this.#drawRadioGroup('paymentRate', NaverEstimate.PREPAYMENT_RATE, this.initialCondition.paymentRate)}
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

    // --- 이벤트 ---

    #bindEvents() {
        this.$naverEstimateView.addEventListener('change', (e) => {
            if (e.target.type !== 'radio') {
                return;
            }

            const $monthlyFee = this.$naverEstimateView.querySelector('#monthlyFee');
            if ($monthlyFee) {
                $monthlyFee.textContent = this.#calculateMonthlyFee();
            }
        });
    }
}
