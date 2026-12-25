# 의존성 보안 패치 — 2026-12-25 (PR #282 후속)

기준: PR #282(`fix/security-next-spring-boot-upgrade`, `bcbedb4`) head.
대상: 루트 pnpm 워크스페이스(`pnpm-lock.yaml`)와 `design-reference/`(`package-lock.json`).
PR #282 의 CI 실패 2건(`security (deps scan)`, `design-reference (npm)`)만 다룬다. `.github/workflows/ci.yml` 은 변경하지 않았다.

## 1. 루트 워크스페이스 (`pnpm audit --audit-level=high`)

변경 전: 취약점 80건(critical 3 / high 26 / moderate 37 / low 14).
변경 후: 취약점 4건(moderate 4, high 이상 0건) — `pnpm audit --audit-level=high` 통과.

### 직접 의존성·개발 도구 갱신

| 패키지 | 이전 → 수정 | 해소한 advisory |
| --- | --- | --- |
| `@sentry/nextjs` (dependencies) | 10.68.0 → 10.78.2 (`^10.75.2`) | critical GHSA-mchm-gjx6-7h55 (Tunnel route 미들웨어 우회) |
| `vitest` (devDependencies) | 4.1.11 → 4.1.12 (`^4.1.12`) | moderate `@vitest/mocker` GHSA-qxg6-89mg-rqv8, GHSA-xp26-3454-mjgp |
| `vite` (devDependencies, 명시) | 8.1.3 → 8.4.5 (`^8.1.7`) | critical GHSA-p4f5-76q4-ffq7, high GHSA-587h-7wmj-h5pm, low/moderate Vite·launch-editor |

`vite` 는 `vitest` 의 전이 의존성으로만 들어와 있어 `pnpm update` 로 올릴 수 없었다. 패치 하한을 직접 devDependency 로 명시해 Vitest 와 같은 인스턴스를 쓰도록 했다(`vitest` peer 는 `^6 || ^7 || ^8`).

### `pnpm-workspace.yaml` overrides (취약 범위에만 패치 하한)

| selector | 적용 결과 | 해소한 항목 |
| --- | --- | --- |
| `cross-spawn@<7.1.1` | 7.0.6 → 7.1.2 | critical GHSA-ghv9-86vm-4v8m, high GHSA-m6qr-m48x-3xhh, GHSA-w3gc-668g-rf8f |
| `vite@<8.1.7` | (직접 의존성으로 8.4.5) | 위 Vite 항목의 재발 방지 |
| `undici@>=7.0.0 <7.30.1` / `undici@>=8.0.0 <8.12.2` | 7.29.0 → 7.30.5, 8.9.0 → 8.14.1 | high 12건(GHSA-rfgv-xxqx-mfg5, GHSA-w293-vg96-wgc3, GHSA-xjj6-f33q-929c, GHSA-4w7w-5xrc-9h26, GHSA-2m5v-pch6-74hx, GHSA-qrxm-fqhp-jwvm) + moderate/low |
| `brace-expansion@<1.1.20` / `>=2.0.0 <2.1.6` / `>=4.0.0 <5.0.11` | 1.1.18 → 1.1.22, 2.1.4 → 2.1.8, 5.0.9 → 5.1.6 | high 6건(GHSA-6j4f-fj2g-mc7p, GHSA-qhr7-859c-m2p7) + moderate |
| `source-map-js@>=1.0.0 <1.2.2` | 1.2.1 → 1.3.0 | high GHSA-68fv-2mgg-jv7q |
| `zod@>=4.0.0 <4.6.6` | 4.5.4 → 4.6.7 | high GHSA-mrhx-c7xc-m3w5 |
| `dompurify@<3.5.0` | 3.4.15 → 3.5.2 | high GHSA-hrxw-jjj6-2g2j + low |
| `parse5@>=7.0.0 <8.1.1` | 8.0.1 → 8.1.1 | high GHSA-wp8c-jm64-5g84 |
| `es-toolkit@>=1.26.0 <1.53.1` | 1.50.0 → 1.54.0 | high GHSA-mc5p-3gj7-h877 |
| `semver@>=6.0.0 <6.3.2` / `>=7.0.0 <7.8.6` | 6.3.1 → 6.3.2, 7.8.5 → 7.8.6 | moderate GHSA-rfgr-cjwv-66j6 |

override 는 모두 지금 설치된 취약 범위에만 걸리도록 selector 를 좁혔다. 상위 패키지가 안전한 버전을 허용하게 되면 `docs/security-dependencies-2026-09-09.md` 의 제거 기준에 따라 뺀다.

### 남은 항목 (moderate 4건, 모두 빌드 도구 전이 의존성)

| 패키지 | 설치 버전 | advisory | 남긴 이유 |
| --- | --- | --- | --- |
| `glob` | 13.0.6 | moderate GHSA-3g3m-2fjr-6pw4, GHSA-qxr8-q827-836c | 안전 버전은 14.0.6+인데 `@sentry/bundler-plugins@10.78.2` 가 `glob: ^13.0.6` 으로 고정. 메이저 강제 override 는 피했다. `@sentry/nextjs` 11.x(메이저)에서 `glob: ^14.0.6` 로 올라간다. |
| `minimatch` | 10.2.6 | moderate GHSA-g3hv-75wg-m249, GHSA-c859-jr93-m5j4 | 안전 버전은 11.0.8+. `glob@13`·`@typescript-eslint`·eslint 생태계가 10.x/3.x/5.x 를 요구해 메이저 강제 override 는 피했다. |

두 항목 모두 `@sentry/bundler-plugins`(Sentry 빌드 플러그인)·ESLint 도구 체인의 dev/build 경로이며 운영 런타임 번들에 포함되지 않는다. high 이상 게이트(`pnpm audit --audit-level=high`)는 통과한다.

## 2. `design-reference/` (`npm audit`)

변경 전: 취약점 4건(critical 1 / high 2 / moderate 1), 고유 advisory 30건 이상.
변경 후: **0건** (`npm audit` exit 0), `npm ci --ignore-scripts`·`npm run build` 성공.

| 패키지 | 이전 → 수정 | 원인·해소 |
| --- | --- | --- |
| `vite` | 6.4.3 → 6.4.6 (`^6.4.3` → `^6.4.6`) | critical GHSA-p4f5-76q4-ffq7 및 launch-editor high/moderate/low. `<=6.4.5` 취약 → 6.4.6 패치 |
| `tailwindcss`, `@tailwindcss/vite` | 4.1.12 → 4.3.5 | `@tailwindcss/oxide@4.1.12` 가 끌어오던 `tar@7.5.22` 제거(oxide 4.3.5 는 `tar` 의존성 없음). `tar <=8.0.1` high 22건 해소. 같은 major(4) 마이너 업그레이드 |
| `semver` | 6.3.1 → 6.3.2 | moderate GHSA-rfgr-cjwv-66j6 (npm audit fix, 기존 `^6.3.1` 범위) |
| `source-map-js` | 1.2.1 → 1.3.0 | high GHSA-68fv-2mgg-jv7q (npm audit fix, 기존 `^1.2.1` 범위) |

`design-reference/package.json` 의 `packageManager`(`npm@11.19.0`)와 `.npmrc`(`ignore-scripts=true`)는 유지했다.

## 검증 (Linux x64, Node 22.22.0, npm 11.19.0, pnpm 11.9.0 — CI 와 같은 버전)

- `pnpm install --frozen-lockfile` (node_modules 삭제 후): 성공
- `pnpm audit --audit-level=high`: exit 0 (moderate 4건만 남음)
- `pnpm --filter web lint`: 오류 없음
- `pnpm --filter web test`: 60파일 444개 테스트 통과 (`security-pipeline.test.ts` 포함)
- `pnpm --filter web build`: Next.js 프로덕션 빌드 성공
- `design-reference`: `npm ci --ignore-scripts` → `npm audit`(0건) → `npm run build`(vite 6.4.6, 2026 modules) 성공

원격 CI·E2E 는 이 패치 브랜치에서 별도로 실행하지 않았다(아래 PR 참조).
