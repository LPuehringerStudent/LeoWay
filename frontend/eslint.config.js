// @ts-check
// Code conventions for the frontend (CONTRIBUTING.md, "Code conventions"), #183. Formatting is Prettier's job.
const eslint = require('@eslint/js');
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

module.exports = defineConfig([
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      tseslint.configs.recommended,
      tseslint.configs.stylistic,
      angular.configs.tsRecommended,
    ],
    processor: angular.processInlineTemplates,
    rules: {
      '@angular-eslint/directive-selector': [
        'error',
        { type: 'attribute', prefix: 'app', style: 'camelCase' },
      ],
      '@angular-eslint/component-selector': [
        'error',
        { type: 'element', prefix: 'app', style: 'kebab-case' },
      ],
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrorsIgnorePattern: '^_' },
      ],
      curly: 'error',
      eqeqeq: ['error', 'always', { null: 'ignore' }],
      // Names say what a thing is: no one-letter names outside short loops and unused parameters.
      'id-length': ['error', { min: 2, exceptions: ['_', 'i', 'j'], properties: 'never' }],
    },
  },
  {
    files: ['**/*.spec.ts'],
    rules: {
      // Test doubles often only implement the part of an interface a test needs.
      '@typescript-eslint/no-explicit-any': 'off',
    },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
  },
]);
