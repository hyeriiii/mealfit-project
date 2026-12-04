# CampusMeal Backend

Java 17, Spring Boot 3.3.10 및 Gradle Wrapper를 사용하는 식약처 영양성분 후보 검색 백엔드입니다. API 계약은 [API_SPEC.md](../API_SPEC.md)에 있습니다.

## 실행

Windows PowerShell에서 이 폴더로 이동하고 Java 17을 확인합니다.

```powershell
java -version
.\gradlew.bat --version
```

공개 메뉴 영양정보 조회는 기본 프로필에서 동작합니다. 후보를 검색하고 승인하려면 **로컬에서만** `nutrition-review-local` 프로필을 실행합니다. 식약처 인증키는 공공데이터포털의 **Decoding(일반 인증키)**를 사용합니다. 관리자 토큰으로는 별도로 생성한 32자 이상의 무작위 비밀을 사용합니다.

```powershell
$campusMealKey = Read-Host 'FOOD_API_KEY (Decoding)' -AsSecureString
$env:FOOD_API_KEY = [System.Net.NetworkCredential]::new('', $campusMealKey).Password
$reviewToken = Read-Host 'CAMPUSMEAL_ADMIN_TOKEN' -AsSecureString
$env:CAMPUSMEAL_ADMIN_TOKEN = [System.Net.NetworkCredential]::new('', $reviewToken).Password
Remove-Variable campusMealKey,reviewToken
.\gradlew.bat bootRun '--args=--spring.profiles.active=nutrition-review-local'
```

프런트엔드 폴더에서 `npm.cmd run dev`를 실행한 뒤 개발 주소 끝에 `/#nutrition-review`를 붙여 엽니다. 해당 화면에는 **관리자 토큰만** 입력합니다. 메뉴를 선택하고 후보를 검색한 다음 원하는 항목을 승인하거나 거절합니다. 관리자 토큰은 화면을 떠나면 지워지며 브라우저 저장소에 넣지 않습니다.

영양 검토 기록, 추정값, 검색 캐시·이력, 찜 집계·리뷰는 서버 실행 폴더의 `.campusmeal/mealfit.sqlite`에 저장됩니다. 기존 JSON은 같은 이름의 DB 문서가 없을 때 한 번 가져옵니다. 백업할 때는 서버를 종료한 뒤 DB 파일을 복사하세요. 서버 프로세스 하나가 이 DB를 사용합니다. 메뉴 목록을 변경하면 백엔드의 `review-menus.json`에도 메뉴 ID와 이름을 함께 반영해야 합니다.

실제 배포 환경의 영구 저장소와 관리자 인증·권한 방식은 미확정입니다. 기존 비빔밥 참고값은 개발 검토 화면에 비교 자료로만 나옵니다. 공개 메뉴의 영양정보는 직접 승인한 식약처 후보로 채웁니다.

### 전체 메뉴 검색

**치즈 추가**는 유제품·치즈 토핑입니다. 학교 메뉴를 선택하면 모짜렐라치즈 검색어가 기본으로 입력됩니다. 기존 API 결과에 치즈 단품이 없으면 [K-FIND](https://various.foodsafetykorea.go.kr/nutrient/general/down/historyList.do) 가공식품·원재료 자료 또는 공공데이터포털의 [가공식품](https://www.data.go.kr/data/15100066/standard.do)·[원재료성식품](https://www.data.go.kr/data/15100065/standard.do) CSV를 사용합니다. K-FIND Excel 파일을 UTF-8 CSV로 저장하거나, 큰 파일은 치즈 행만 추려 저장합니다. 관리자 화면에서 행을 선택하거나 원본을 직접 입력한 뒤 공식 출처 URL과 대조 확인을 남겨 **검토 후보로 등록**합니다. API 요청 주소 대신 공개 자료 페이지 주소를 사용합니다.

등록 결과는 검토 대기로 표시됩니다. 기존 식품코드나 승인 기록은 덮어쓰지 않습니다. 별도로 승인한 치즈 단품은 메뉴 상세에 원본 기준량과 함께 모짜렐라 치즈 참고 영양정보로 표시됩니다. 학교 제품과 토핑 중량을 확인하기 전에는 실제 배식량으로 환산하지 않습니다.

관리자 화면의 **현황 불러오기**로 기존 후보와 승인 여부를 확인한 후 **미검색·실패 메뉴 검색**을 누릅니다. 백엔드는 한 번에 한 작업으로 일반 식사, 토핑·추가 메뉴 순으로 처리합니다. 원래 학교 메뉴명에서 후보가 없으면 음식의 핵심 명칭이나 등록된 대체 검색어를 순서대로 확인합니다. 원래 이름을 포함해 메뉴당 최대 5개 검색어의 첫 페이지(각 20건)를 조회하며, 첫 후보가 나오는 검색어에서 중단합니다. 식약처가 반환한 이름은 검색어와 완전히 일치하거나 공백·기호를 정리한 두 이름 중 하나가 다른 이름에 포함되는 경우 후보로 가져옵니다. 후보의 정확 일치 여부는 원래 학교 메뉴명으로 별도 판정합니다.

계획된 검색어에서 후보를 찾지 못하면 현황 표에 영양정보 없음이 표시됩니다. 메뉴별 **식약처 검색어**를 직접 변경하거나 페이지를 추가로 조회할 수 있습니다. 현황 표와 후보 카드에는 사용한 검색어가 표시됩니다. 이전에 저장된 후보의 검색어는 미기록으로 표시합니다. 대체 검색 후보의 조리법과 원재료 적합성은 관리자가 검토하며, 검색만으로 공개 영양정보가 바뀌지 않습니다.

요청 시작 간 기본 간격은 750ms이며, 일시적 장애는 최초 호출을 포함해 최대 3회 시도합니다. 인증 또는 호출 제한 오류가 지속되면 남은 메뉴 검색을 중단합니다. 기존 후보가 있는 메뉴는 넘어가고, 성공한 페이지(빈 결과 포함)는 승인 저장 파일 옆의 `.search-cache.json` 파일에 보존해 같은 검색어와 페이지에 재사용합니다. 메뉴별로 확인한 검색어는 `.search-terms.json`에 보존합니다. 이전 검색에서 원래 메뉴명의 후보가 0건이었다면 빈 결과를 재사용해 바로 대체어로 넘어갑니다.

현황 표의 메뉴명을 눌러 후보 비교를 엽니다. 주의가 없는 후보는 **일괄 승인에 선택**을 표시한 뒤 **선택 N건 일괄 승인**에서 내용과 식품코드를 확인하고 확정합니다. 주의나 부적합 표시가 있는 후보는 개별 **승인**에서 경고를 확인합니다. 부적합 후보와 조리 구성 주의 후보는 실제 메뉴와의 관련성 및 승인 근거를 모두 남겨야 합니다. **거절 취소**를 누르면 해당 후보만 검토 대기로 돌아갑니다.

이미 승인된 값은 **승인 변경 → 이 후보로 변경 → 승인 변경 확정**으로 교체합니다. 확정 화면의 변경 전후 기준량과 영양성분을 각각 확인합니다. 새 값에 주의가 있으면 관련성과 승인 근거가 필요합니다. 이전 승인값은 확정 전까지 유지되고, 확정 후에는 **승인 변경 이력 보기**에서 확인할 수 있습니다. 기존 JSON은 그대로 읽으며 첫 변경 시 승인값과 이력을 같은 파일에 함께 저장합니다.

**미승인 메뉴 추가 검색**은 승인 기록이 없는 메뉴만 대상으로 합니다. 기존에 검토 가능한 후보가 있으면 그 후보를 재사용하고, 마라맛처럼 저장 후보가 모두 부적합하면 소스·토핑·밥·완성 음식 등 분류별 검색어를 순서대로 확인합니다. 검색어와 원본 식품명으로 걸러내는 보수적인 규칙이며, 검토 가능 표시는 조리법이나 원재료가 일치한다는 판정을 뜻하지 않습니다.

API에 적합한 후보가 없다면 [식약처 K-FIND 공식 다운로드](https://various.foodsafetykorea.go.kr/nutrient/general/down/list.do)의 음식 DB(쌀밥·완성 음식) 또는 가공식품 DB(제품이 확인된 소스·치즈)를 대조할 수 있습니다. 메뉴와 맞는 원료·조리 상태, 식품코드, 기준량, 자료 버전을 확인합니다. 치즈 추가는 위 CSV 가져오기 또는 직접 등록 절차로 검토 후보를 추가할 수 있습니다. 다른 메뉴의 K-FIND 링크는 수동 대조용입니다.

떡만두라면을 선택하면 **라면·떡·만두 검색**을 각각 실행할 수 있습니다. 재료 결과는 검색 캐시만 사용하며 메뉴의 승인 후보로 가져오지 않습니다. 사용 제품과 중량을 확인하기 전에는 전체 메뉴 값을 합산하지 않습니다. 마라맛에 승인된 참고값이 있더라도 식약처 원본 기준량을 그대로 표시합니다. 매운온국밥은 국물과 주요 재료 구성에 대한 주의가 표시되며, 개별 승인 시 관련성과 근거가 필요합니다.

떡만두라면과 마라맛에서는 **재료 기반 추정 영양정보**를 별도로 저장할 수 있습니다. 떡만두라면은 세 재료를 각각 검색하고, 마라맛은 메뉴별 후보에서 소스를 선택합니다. 실제 제품·가식부 중량과 공식 후보의 조리 상태가 일치하는지 확인해야 합니다. 라면 후보가 조리된 국물을 포함하는 기준이라면 입력 중량도 같은 기준이어야 합니다. 각 성분은 공식 기준값에 확인한 중량을 나눈 기준량 비율을 곱해서 합산합니다. 성분 누락은 미확인으로 남기고, mL 및 불명확한 기준량은 중량으로 환산하지 않습니다. 추정 기록은 SQLite의 별도 문서에 저장됩니다. 세 재료가 모두 입력된 떡만두라면은 1인분 값으로 활용할 수 있고, 마라 소스만 계산한 값은 구성품 참고용입니다.

메뉴별 제공량의 근거와 계산 범위는 `src/main/resources/meal-portions.json`에 관리합니다. 해당 학식의 공식 제공량은 `OFFICIAL`, 유사 메뉴나 제품 자료를 활용한 중량은 `ESTIMATED`, 제공량 미확인은 `UNKNOWN`으로 표시합니다. 환산에는 프로필에 연결된 승인 식품 코드의 100g 데이터만 사용합니다. 승인값을 다른 식품으로 교체하면 제공량 프로필도 함께 검토해야 합니다. 찌개처럼 원본이 식사의 일부만 설명하는 경우에는 범위를 표시하고 식사 전체의 추천 영양 순위에는 포함하지 않습니다. `GET /api/tools/campusmeal/menus/{menuId}/portion`에서 원본과 환산 정보를 별개의 필드로 반환합니다.

서버를 종료한 뒤 실행 터미널에서 `Remove-Item Env:FOOD_API_KEY,Env:CAMPUSMEAL_ADMIN_TOKEN`으로 두 환경변수를 지울 수 있습니다.

## 빌드와 테스트

```powershell
.\gradlew.bat build
.\gradlew.bat test
```

macOS 및 Linux에서는 `./gradlew`를 사용합니다. 처음 실행할 때 Gradle과 Maven 의존성을 다운로드합니다. 테스트는 실제 인증키 없이 요청과 응답을 모의합니다. 실행 가능한 JAR은 `build/libs/`에, 테스트 리포트는 `build/reports/tests/test/index.html`에 생성됩니다.

## Hidden menus

The original menu records and nutrition review files are kept. To restore an item, remove its ID from the frontend hidden list in frontend/src/data/menus.ts and from the backend hidden list in CampusMealCatalog (or override campusmeal.hidden-menu-ids), then rebuild both applications.
