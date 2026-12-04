# Mealfit

충남대학교 제1학생회관 학식을 탐색하고, 예산·식단 목표·취향에 맞는 메뉴를 추천받고, 식단과 학식비를 기록하는 대학생용 서비스입니다. 개인화 추천은 조건에 맞는 메뉴에 KNN을 적용하며, 메뉴 상세에는 근거가 있는 경우 예상 1인분 영양정보와 원본 자료를 표시합니다. 학식 라운지, 메뉴 리뷰, 공용 채팅도 제공합니다.

- 처음 실행하는 팀원은 이 문서의 실행 순서를 따르세요.
- 개발 구조와 운영은 [인수인계.md](인수인계.md), 화면 수정은 [UI_디자인_가이드.md](UI_디자인_가이드.md)를 참고하세요.
- 구현·미완성 현황과 이번 사본의 검증 범위는 [개발_현황_및_검증.md](개발_현황_및_검증.md)에 있습니다.
- 기존 [API_SPEC.md](API_SPEC.md)와 [백엔드 README](backend/README.md)도 포함되어 있습니다. 신규 커뮤니티 기능과 예산 입력 검증은 현재 코드와 인수인계 문서를 우선하세요.

## Windows에서 실행

1. Node.js 22.x와 npm, Java JDK 17을 설치하고 새 PowerShell에서 `node --version`, `npm.cmd --version`, `java -version`으로 확인하세요. 여러 JDK가 있다면 JAVA_HOME과 PATH를 확인하세요. Gradle 8.12.1은 Wrapper로 설치되며 별도 설치가 필요 없습니다. 첫 의존성 설치에는 인터넷 연결이 필요합니다.
2. 저장소를 클론한 후 프로젝트 루트에서 터미널을 두 개 엽니다.

```powershell
git clone https://github.com/hyeriiii/mealfit-project.git
cd mealfit-project
```
3. 첫 터미널에서 백엔드를 실행합니다.

```powershell
cd backend
if (!(Test-Path .campusmeal/nutrition-reviews.json)) {
    New-Item -ItemType Directory -Force .campusmeal | Out-Null
    Copy-Item seed/nutrition-reviews.json .campusmeal/nutrition-reviews.json
}
.\gradlew.bat bootRun
```

4. 서버가 시작되면 두 번째 터미널에서 프론트엔드를 실행합니다.

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

5. 브라우저에서 http://localhost:5173/ 를 엽니다. Vite가 다른 포트를 표시하면 터미널의 Local 주소를 사용하세요. Vite는 /api 요청을 http://127.0.0.1:8080 으로 전달합니다. 두 프로세스는 각각 Ctrl+C로 종료합니다.

초기 영양 매칭은 `backend/seed/nutrition-reviews.json`에 있습니다. 백엔드는 기존 JSON을 최초 실행 때 `backend/.campusmeal/mealfit.sqlite`로 가져옵니다. 영양 승인·캐시, 학식 라운지, 메뉴 리뷰, 채팅은 SQLite에 저장됩니다.

개인 식단 기록, 예산, 추천 설정은 해당 브라우저의 앱 주소에 저장됩니다. 이전 주소에서 저장한 브라우저 데이터는 이전 주소에서 계속 열 수 있습니다.

macOS 또는 Linux에서는 첫 터미널에서 아래 명령을 실행하세요. 두 번째 터미널에서는 프로젝트 루트에서 `cd frontend`, `npm ci`, `npm run dev`를 순서대로 실행합니다.

```sh
cd backend
mkdir -p .campusmeal
test -e .campusmeal/nutrition-reviews.json || cp seed/nutrition-reviews.json .campusmeal/nutrition-reviews.json
sh ./gradlew bootRun
```

## 두 기기에서 채팅

각 기기에서 같은 밀핏 서버 주소를 열고 **채팅 → 회원가입**에서 서로 다른 계정을 만듭니다. 공용 채팅방에서 주고받은 메시지와 계정은 서버의 SQLite에 저장됩니다. 화면에는 최근 메시지 100개가 표시됩니다.

같은 Wi-Fi에서 시험하려면 프로젝트 루트에서 화면을 빌드하고, 백엔드를 `lan` 프로필로 실행합니다. 이미 8080에서 실행 중인 밀핏 백엔드가 있다면 먼저 종료합니다.

```powershell
npm.cmd run build --prefix frontend
cd backend
.\gradlew.bat bootRun '--args=--spring.profiles.active=lan'
```

두 기기에서 `http://<서버 PC의 IPv4 주소>:8080/`로 접속합니다. 이 HTTP 주소는 신뢰할 수 있는 네트워크에서 테스트용 비밀번호로만 사용하세요. 학교 Wi-Fi 등 공유 네트워크에서 실제 비밀번호를 쓰려면 HTTPS를 구성해야 합니다.

## GitHub 협업

```powershell
git clone https://github.com/hyeriiii/mealfit-project.git
cd mealfit-project
git switch -c feature/your-task
```

테스트 후 기능 브랜치를 푸시하고 GitHub에서 main을 대상으로 PR을 만드세요. 비공개 저장소라면 소유자에게 저장소 접근 권한을 받아야 합니다.

## 외부 API와 관리자 설정

일반 추천과 승인 영양정보 조회는 배포본에 들어 있는 승인 데이터로 실행할 수 있습니다. 신규 식약처 후보 검색이 필요할 때만 공공데이터포털에서 식품영양성분DB정보 API 일반 인증키(Decoding)를 발급받습니다. 키나 토큰은 소스, README, GitHub, 채팅, 터미널 출력에 남기지 마세요.

백엔드 실행 터미널에서 비밀 입력을 받아 현재 세션 환경변수로 넘깁니다.

```powershell
$keyInput = Read-Host 'FOOD_API_KEY (Decoding)' -AsSecureString
$env:FOOD_API_KEY = [System.Net.NetworkCredential]::new('', $keyInput).Password
Remove-Variable keyInput
```

관리자 기능이 필요하면 별도의 **32자 이상 무작위 토큰**을 생성해 아래와 같이 설정합니다. 이미 서버가 켜져 있다면 종료한 뒤 같은 터미널에서 검토 프로필로 실행합니다.

```powershell
$tokenInput = Read-Host 'CAMPUSMEAL_ADMIN_TOKEN' -AsSecureString
$env:CAMPUSMEAL_ADMIN_TOKEN = [System.Net.NetworkCredential]::new('', $tokenInput).Password
Remove-Variable tokenInput
.\gradlew.bat bootRun '--args=--spring.profiles.active=nutrition-review-local'
```

Vite 개발 주소의 /#nutrition-review 에서 서버에 설정한 관리자 토큰을 입력합니다. 이 프로필의 서버는 루프백에 바인딩됩니다. 예시 환경변수 파일은 이름만 안내하며 Spring Boot가 그 파일을 자동으로 읽는 구성은 아닙니다.

macOS 또는 Linux에서는 Bash에서 필요한 변수만 입력하고 같은 터미널에서 백엔드를 시작하세요.

```bash
read -rs -p 'FOOD_API_KEY: ' FOOD_API_KEY; printf '\n'
export FOOD_API_KEY
read -rs -p 'CAMPUSMEAL_ADMIN_TOKEN: ' CAMPUSMEAL_ADMIN_TOKEN; printf '\n'
export CAMPUSMEAL_ADMIN_TOKEN
sh ./gradlew bootRun --args=--spring.profiles.active=nutrition-review-local
```

## 테스트 및 빌드

```powershell
# frontend 디렉터리에서
npm.cmd ci
node --experimental-strip-types --test (Get-ChildItem tests -Filter '*.test.mjs').FullName
npm.cmd run build

# 다른 터미널의 backend
.\gradlew.bat build test
```

프론트엔드 산출물은 `frontend/dist`, 백엔드 실행 JAR는 `backend/build/libs`에 생깁니다. JAR 실행 시 작업 디렉터리를 `backend`로 두어 같은 SQLite DB를 사용하도록 하세요.
