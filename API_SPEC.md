# CampusMeal API 명세

## 4단계 개발 응답

현재 경로는 싱크인사이트 검토 전 희망 경로입니다. 이 문서의 JSON 예시는 CampusMeal의 임시 개발 응답 형식입니다.

후보 조회와 검토는 `nutrition-review-local` 프로필에서만 사용합니다. 로컬 연결과 별도의 관리자 Bearer 토큰이 필요합니다.

```http
GET /api/tools/campusmeal/nutrition/search?name=%EB%B9%84%EB%B9%94%EB%B0%A5
```

| 쿼리 | 조건 |
| --- | --- |
| `name` | 필수. 앞뒤 공백을 제거한 음식명 1~100자 |
| `pageNo` | 선택. 1 이상의 정수. 기본값 1 |
| `numOfRows` | 선택. 1~100의 정수. 기본값 20 |

HTTP 200 모의 응답 예시입니다. 식품코드와 수치는 응답 형식을 설명하는 예시입니다.

```json
{
  "query": "비빔밥",
  "pageNo": 1,
  "numOfRows": 20,
  "totalCount": 1,
  "candidates": [
    {
      "foodCode": "MOCK-001",
      "foodName": "비빔밥",
      "exactMatch": true,
      "reviewStatus": "PENDING_REVIEW",
      "servingSize": "100g",
      "energyKcal": 142,
      "proteinG": 6.86,
      "fatG": null,
      "carbohydrateG": 18.84,
      "sugarsG": null,
      "sodiumMg": 232,
      "source": "식품의약품안전처 식품영양성분DB정보 Open API"
    }
  ]
}
```

- 한 요청은 식약처 결과의 한 페이지를 반환합니다. `totalCount`를 사용할 수 없으면 `null`입니다.
- `exactMatch`는 앞뒤 공백과 유니코드 NFC 차이를 정리한 뒤 이름 전체를 비교합니다. 동일명이 여러 건이면 모두 후보로 반환합니다. 유사명 후보도 식약처 응답에 포함된 경우 반환합니다.
- 음식명으로 직접 조회한 결과는 모두 `PENDING_REVIEW`입니다. 메뉴별 검토 화면의 검색으로 가져온 후보는 아래 검토 저장소에만 추가됩니다.
- `servingSize`는 식약처가 제공한 기준량입니다. 빈 값, 누락, 숫자로 해석할 수 없는 영양성분은 `null`입니다. 식약처가 제공한 숫자 0은 그대로 반환합니다. 제공량 추정과 단위 환산은 하지 않습니다.

| HTTP 상태 | 응답 |
| --- | --- |
| 200 | 현재 페이지의 후보 목록. 결과가 없으면 `candidates: []` |
| 400 | `INVALID_SEARCH`. 음식명이나 페이지 값이 유효하지 않음 |
| 502 | `FOOD_API_UNAVAILABLE`. 외부 연결, 응답 형식 또는 식약처 오류 |
| 503 | `FOOD_API_NOT_CONFIGURED`. 백엔드에 인증키가 설정되지 않음 |

오류 예시입니다.

```json
{"code":"FOOD_API_UNAVAILABLE","message":"식약처에서 영양성분을 가져오지 못했습니다.","reason":"ACCESS_DENIED"}
```

`502`의 `reason`은 백엔드가 분류한 고정값입니다. `ACCESS_DENIED`는 인증키 또는 서비스 접근 거부, `RATE_LIMITED`는 호출량 제한, `CONNECTION_ERROR`는 연결 또는 타임아웃 문제입니다. `INVALID_RESPONSE`, `HTTP_ERROR`, `PROVIDER_ERROR`는 각각 응답 형식, HTTP 상태, 식약처 서비스 오류를 나타냅니다.

## 외부 식약처 호출

백엔드가 `serviceKey`, `FOOD_NM_KR`, `pageNo`, `numOfRows`, `type=json`으로 조회합니다. `serviceKey`는 서버 환경변수 `FOOD_API_KEY`에서 가져옵니다. 원본 요청 URL과 외부 오류 본문은 클라이언트 응답에 포함하지 않습니다.

| 식약처 응답 필드 | 개발 응답 필드 |
| --- | --- |
| `FOOD_CD`, `FOOD_NM_KR` | `foodCode`, `foodName` |
| `SERVING_SIZE` | `servingSize` |
| `AMT_NUM1`, `AMT_NUM3`, `AMT_NUM4` | `energyKcal`, `proteinG`, `fatG` |
| `AMT_NUM6`, `AMT_NUM7`, `AMT_NUM13` | `carbohydrateG`, `sugarsG`, `sodiumMg` |

[공공데이터포털 식품의약품안전처 식품영양성분DB정보](https://www.data.go.kr/data/15127578/openapi.do)

## 싱크인사이트 검토 필요 사항

- 최종 도구 경로 및 이 검색 엔드포인트의 노출 범위
- `CommonResponse`의 성공·오류 JSON 구조, 상태 코드와 페이지 정보 표현
- JWT Bearer 적용 대상, 발급자, 대상 서비스, 키 배포 및 토큰 검증 정책. 현재 검토용 Bearer 토큰은 로컬 공유 비밀이며 JWT 계약은 별도로 확정합니다.
- 도구 매니페스트 필수 필드와 SR 요청에 첨부할 명세 형식

## 맞춤 메뉴 추천의 선택적 KNN

`POST /api/tools/campusmeal/recommendations`에 `portionRanking: true`와 `useKnn: true`를 함께 보내면, 기존 필터와 점수에 Mealfit KNN v1을 적용합니다. `useKnn`을 생략하거나 `false`로 보내면 기존 규칙만 실행합니다.

필터를 통과한 후보 중 검토된 1인분 특징이 완전한 메뉴에 한해, 열량·단백질·탄수화물·지방·가격을 메뉴 목록 기준 min-max 정규화하고 유클리드 거리로 가장 가까운 선호 메뉴를 최대 3개 찾습니다. 자기 자신은 이웃에서 제외합니다. 명시 선호(3), 높은 별점·찜(2), 식단 기록(1)의 가중 평균 유사도에 30을 곱해 기존 점수에 더합니다. 등록된 알레르기가 있으면 정보 미확인 메뉴도 KNN 후보에서 제외합니다.

기존 배열 응답은 유지합니다. KNN 점수가 순위에 반영된 항목만 선택적 `ai: { model, neighbors, reason }` 필드를 반환합니다. 신뢰 가능한 비교 자료나 사용자 신호가 부족하거나 유사도 차이가 없으면 기존 규칙을 사용합니다. 개인정보 저장소 및 인증·플랫폼 공통 응답 계약은 이 변경에서 변경하지 않습니다.

## 메뉴별 영양성분 검토

| 경로 | 접근과 응답 |
| --- | --- |
| `GET /api/tools/campusmeal/menus/{menuId}/nutrition` | 공개. 승인 후보 1건을 `200`으로 반환하거나, 승인 후보가 없으면 `204` |
| `GET /api/tools/campusmeal/admin/nutrition/{menuId}` | 로컬 관리자. 저장된 해당 메뉴 후보 배열 반환 |
| `POST /api/tools/campusmeal/admin/nutrition/{menuId}/search?pageNo=1&term=...` | 로컬 관리자. `term` 생략 시 서버의 메뉴명으로 검색. 응답에 실제 검색어를 반환하고, 후보를 검토 대기로 추가하며 기존 결정을 보존 |
| `POST /api/tools/campusmeal/admin/nutrition/batch/search-unapproved` | 로컬 관리자. 이미 승인된 메뉴를 건너뛰고 메뉴 종류별 검색어로 추가 조회 시작. `202`와 검색 현황 반환 |
| `POST /api/tools/campusmeal/admin/nutrition/ramen-2/ingredients/{ingredient}/search` | 로컬 관리자. `RAMEN`, `RICE_CAKE`, `DUMPLING`의 참고 후보를 각각 반환. 메뉴 후보 또는 승인 레코드를 변경하지 않음 |
| `PUT /api/tools/campusmeal/admin/nutrition/{menuId}/decision` | 로컬 관리자. 기존 `foodCode`를 `APPROVED` 또는 `REJECTED`로 결정. `PENDING_REVIEW`는 거절된 후보를 다시 검토할 때 사용 |
| `PUT /api/tools/campusmeal/admin/nutrition/{menuId}/replacement` | 로컬 관리자. JSON의 `previousFoodCode`, `foodCode`, `confirmed: true`로 승인값 변경. 주의 후보는 `relationship`과 `reason` 필요. 현재 승인 코드가 달라지면 `409` |
| `GET /api/tools/campusmeal/admin/nutrition/{menuId}/history` | 로컬 관리자. 해당 메뉴의 변경 시각과 변경 전후 승인 스냅샷 반환 |

프로필을 끄면 검토 경로는 `404`입니다. 프로필에 올바른 관리자 토큰이 준비되면 토큰 누락·불일치는 `401`, 비루프백 연결은 `403`입니다. 메뉴당 한 후보만 승인되며, 새 후보를 승인하면 이전 승인 후보는 검토 대기로 돌아갑니다. 승인 후보를 거절하면 다시 승인할 때까지 공개 조회는 `204`를 반환합니다.

관리자 토큰이 미설정이거나 32자 미만이면 로컬 프로필에서도 검토 요청을 `403`으로 차단합니다. 로컬 JSON은 단일 서버 개발용이며, 운영 저장소와 관리자 인증 체계는 싱크인사이트 검토 후 확정합니다.

경고가 있는 후보는 개별 승인에서 `confirmed: true`가 필요합니다. 부적합 판정 또는 조리 구성 주의가 있는 경우 `relationship`(실제 메뉴와의 관련성), `reason`(승인 근거)도 각각 필수입니다. 누락하거나 해당 후보를 일괄 승인하면 `422`를 반환합니다. 근거는 관리자 조회에만 제공됩니다. 근거를 입력해 예외 승인한 값은 공개 화면에 유사 식품 참고 영양정보로 표시하며 추천 영양 순위에는 사용하지 않습니다.
