# urijip-server

가족 안전 + 소통 앱 '우리집'의 백엔드 서버입니다. 모바일 앱(Flutter)과 관리자 웹(React)이 쓰는 모든 API를 담당합니다.

## 기획서

기능, API, DB 설계는 노션 기획서를 따릅니다.

- [우리집 기능명세서 (초안)](https://app.notion.com/p/3edecd8444f881e89e9cedb53f2f6eaa): 개요, 공통 정책, 기능 목록
- 하위 페이지: 역할별 업무 분담, API 명세서, ERD

## 기술 스택

### 언어·빌드

| 기술 | 버전 | 용도 |
| --- | --- | --- |
| Java | 25 | 언어 |
| Spring Boot | 4.1.1 | 프레임워크 |
| Gradle (Groovy DSL, wrapper) | | 빌드 |

### 웹

| 기술 | 용도 |
| --- | --- |
| Spring Web MVC | REST API |
| Spring Validation | 요청 값 검증 |
| Jackson 3 | JSON 변환 |
| springdoc-openapi 3.1.1 | Swagger UI |
| Lombok | 보일러플레이트 제거 |

### 실시간

| 기술 | 용도 |
| --- | --- |
| Spring WebSocket (STOMP) | 채팅·위치·SOS·읽음 실시간 전달 |

### 인증·보안

| 기술 | 용도 |
| --- | --- |
| Spring Security | 경로별 인증·권한, CORS |
| jjwt 0.13.0 | JWT 발급·검증 (Access 30분, Refresh 14일) |
| BCrypt | 비밀번호 저장 |
| AES | 계좌번호 암호화 |

### 데이터베이스

| 기술 | 버전 | 용도 |
| --- | --- | --- |
| MySQL | 8.4 | DB (로컬은 Docker Compose, 운영은 AWS RDS) |
| Spring Data JPA (Hibernate) | | DB 접근 (`ddl-auto: validate`) |
| Flyway | | 스키마 마이그레이션 |

### 파일 저장

| 기술 | 버전 | 용도 |
| --- | --- | --- |
| AWS S3 (AWS SDK for Java) | 2.39.6 | 사진 저장 (비공개 버킷 + 서명 URL) |
| Thumbnailator | 0.4.21 | 사진 썸네일 생성 |
| LocalStack | 4.14.0 | 로컬·테스트에서 S3 대신 사용 |

### 푸시 알림

| 기술 | 버전 | 용도 |
| --- | --- | --- |
| Firebase Admin SDK (FCM) | 9.11.0 | 앱 푸시 알림 |

### 모니터링·로그

| 기술 | 버전 | 용도 |
| --- | --- | --- |
| Spring Boot Actuator | | 상태 확인 (`/readyz`, `/livez`) |
| Micrometer + Prometheus | 3.5.0 | 지표 수집 |
| Micrometer Tracing (Brave) | | 요청마다 `traceId`·`spanId` |
| Grafana Loki | 3.5.3 | 로그 저장 |
| Grafana Alloy | 1.10.0 | 로그 수집 |
| Grafana | 12.1.0 | 대시보드 |

### 테스트

| 기술 | 용도 |
| --- | --- |
| JUnit 5, AssertJ, Mockito | 단위·통합 테스트 |
| MockMvcTester | 컨트롤러 테스트 |
| Testcontainers (MySQL, LocalStack) | 실제 DB·S3로 테스트 |
| ArchUnit 1.5.1 | 패키지 구조·의존 방향 검사 |

### 배포·인프라

| 기술 | 용도 |
| --- | --- |
| Docker (Eclipse Temurin 25), Docker Compose | 서버 이미지, 로컬 MySQL·LocalStack·모니터링 |
| GitHub Actions | CI(빌드·테스트), 이미지 빌드, EC2 자동 배포 |
| GitHub Container Registry | 서버 이미지 저장 |
| AWS EC2, RDS, S3, IAM | 운영 서버, DB, 파일, 권한 |

## 시작하기

준비물은 JDK 25와 Docker입니다. Docker는 실행 중이어야 합니다.

```bash
git clone https://github.com/urijip-team/urijip-server.git
cd urijip-server
./gradlew bootRun
```

`bootRun`을 실행하면 `compose.yaml`의 MySQL 컨테이너가 자동으로 뜹니다. DB를 따로 설치하지 않아도 됩니다.

## API 문서

서버를 띄운 뒤 <http://localhost:8080/swagger-ui.html>에서 Swagger UI를 봅니다. 운영 프로파일에서는 꺼져 있습니다.

## 모니터링 (로컬)

프로메테우스(지표), Loki(로그), 그라파나(화면)를 `compose.yaml`의 `monitoring` 프로파일로 띄웁니다. `bootRun`은 이 컨테이너들을 띄우지 않으므로 필요할 때 따로 실행합니다.

```bash
docker compose --profile monitoring up -d   # 모니터링 켜기
./gradlew bootRun
docker compose --profile monitoring stop    # 끄기
```

| 주소 | 내용 |
| --- | --- |
| <http://localhost:3001> | 그라파나. `urijip` 폴더의 `urijip-server` 대시보드(요청 수, 5xx 비율, 응답 시간 p95, JVM 힙, DB 커넥션, 로그) |
| <http://localhost:9090> | 프로메테우스. 서버의 `/actuator/prometheus`를 15초마다 가져갑니다 |

- 서버는 로그를 콘솔과 `logs/urijip-server.log`(JSON)에 남기고, Alloy가 이 파일을 Loki로 보냅니다.
- 요청마다 `traceId`가 붙습니다. 대시보드 위의 검색 칸에 `traceId`를 넣으면 그 요청의 로그만 모아 볼 수 있습니다.
- 운영은 지표를 관리 포트(8081)로만 내보내고, EC2에서 같은 구성을 띄웁니다([deploy/README.md](deploy/README.md#6-모니터링)).

## 빌드와 테스트

```bash
./gradlew build   # 컴파일 + 전체 테스트
./gradlew test    # 테스트만
```

테스트는 Testcontainers로 실제 MySQL을 띄우므로 Docker가 필요합니다.

## 프로파일

| 프로파일 | 용도 | 특징 |
| --- | --- | --- |
| `local` (기본값) | 로컬 개발, 테스트, CI | Swagger 켜짐 |
| `prod` | 운영 | Swagger 꺼짐 |

두 프로파일 모두 테이블은 Flyway가 `src/main/resources/db/migration`의 SQL로 만들고, Hibernate는 엔티티와 맞는지 검증만 합니다(`ddl-auto: validate`).

운영 프로파일로 실행하려면 `SPRING_PROFILES_ACTIVE=prod`를 지정합니다.

## 환경변수

로컬(`local`)은 지정하지 않아도 Compose의 MySQL·LocalStack 값을 씁니다. 운영(`prod`)은 아래 값을 줍니다.

| 이름 | 설명 | 운영 |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | 프로파일 | `prod` (이미지 기본값) |
| `DB_URL` | JDBC 접속 주소 | 필수 |
| `DB_USERNAME` | DB 사용자 | 필수 |
| `DB_PASSWORD` | DB 비밀번호 | 필수 |
| `JWT_SECRET` | JWT 서명 키 (32바이트 이상) | 필수 |
| `AES_KEY` | 계좌번호 암호화 키 (Base64, 32바이트) | 필수. 바꾸면 저장된 계좌번호를 못 읽는다 |
| `S3_BUCKET` | 사진 버킷 (비공개) | 필수 |
| `AWS_REGION` | S3 리전 | 선택, 기본 `ap-northeast-2` |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | S3 자격 증명 | IAM 역할을 쓰면 불필요 |
| `CORS_ALLOWED_ORIGINS` | 관리자 웹 주소(쉼표로 여러 개) | 관리자 웹을 쓰면 필수. 없으면 브라우저 요청을 모두 막는다 |
| `FIREBASE_CREDENTIALS_PATH` | Firebase 서비스 계정 키 파일 경로 | 선택. 없으면 푸시를 보내지 않고 로그만 남긴다 |

## 배포

EC2 + RDS 자동 배포 설정은 [deploy/README.md](deploy/README.md)에 있습니다.

`main`에 머지되면 GitHub Actions(`.github/workflows/image.yml`)가 이미지를 만들어 `ghcr.io/urijip-team/urijip-server`에 올립니다. 태그는 `latest`와 커밋 SHA입니다.

```bash
docker run -d -p 8080:8080 \
  -e DB_URL=jdbc:mysql://<host>:3306/urijip -e DB_USERNAME=... -e DB_PASSWORD=... \
  -e JWT_SECRET=... -e AES_KEY=... -e S3_BUCKET=... \
  -v /secure/firebase.json:/secrets/firebase.json:ro -e FIREBASE_CREDENTIALS_PATH=/secrets/firebase.json \
  ghcr.io/urijip-team/urijip-server:<커밋 SHA>
```

- 테이블은 서버가 뜰 때 Flyway가 만들거나 바꿉니다.
- 상태 확인은 `GET /readyz`입니다(인증 없음). `/actuator/*`는 관리 포트 8081에만 있으며, 8081은 호스트에 내보내지 않습니다.
- 이미지는 root가 아닌 사용자로 실행되고, JVM 메모리는 컨테이너 메모리의 75%까지 씁니다.

## 패키지 구조

도메인별로 나누고, 도메인마다 같은 하위 패키지를 둡니다.

```
com.urijip.server
├── member/          # controller, service, repository, entity, dto
├── family/
├── chat/
├── schedule/
└── global/          # config, entity, exception, response, security
```

호출 방향은 `controller → service → repository`입니다. 이 규칙은 `ArchitectureTest`가 검사합니다.

## 작업 방식

- `main`에 직접 커밋하지 않습니다. 작업마다 `<type>/<짧은-영문-이름>` 브랜치를 만들고 PR로 합칩니다.
- 커밋 메시지와 PR 제목은 `<type>: <한국어 설명>` 형식입니다. type은 `feat`, `fix`, `refactor`, `test`, `docs`, `chore` 중 하나입니다.
- PR을 올리면 CI가 `./gradlew build`를 돌립니다. 통과해야 합칩니다.
