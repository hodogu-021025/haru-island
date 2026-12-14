import js from '@eslint/js'
import eslintConfigPrettier from 'eslint-config-prettier/flat'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import { defineConfig, globalIgnores } from 'eslint/config'
import globals from 'globals'
import tseslint from 'typescript-eslint'

const FEATURE_BOUNDARY = {
  group: ['@/features/*/*'],
  message:
    '다른 기능은 그 기능 폴더의 index.ts가 내보낸 것만 씁니다 (@/features/기능이름). 같은 기능 안에서는 상대 경로로 가져오세요.',
}

const AXIOS_ONLY_IN_SHARED = {
  name: 'axios',
  message:
    'API는 @/shared/api의 apiClient로만 부릅니다. 토큰 재발급과 에러 처리를 한 곳에서 하기 위해서입니다.',
}

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      js.configs.recommended,
      tseslint.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      globals: globals.browser,
    },
    rules: {
      '@typescript-eslint/no-explicit-any': 'error',
      'no-restricted-imports': [
        'error',
        { patterns: [FEATURE_BOUNDARY], paths: [AXIOS_ONLY_IN_SHARED] },
      ],
    },
  },
  {
    // axios를 직접 쓰는 곳은 공통 API 클라이언트뿐이다.
    files: ['src/shared/api/**/*.{ts,tsx}'],
    rules: {
      'no-restricted-imports': ['error', { patterns: [FEATURE_BOUNDARY] }],
    },
  },
  // 코드 모양은 Prettier가 맡으므로, 모양에 관한 ESLint 규칙은 끈다. 항상 마지막에 둔다.
  eslintConfigPrettier,
])
