#!/usr/bin/env bash
set -euo pipefail
backoffice_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
banking_root="$(dirname "$backoffice_root")"
compare_contract() {
  local owner="$1" source_root="$2" contract="$3"
  if ! cmp -s "$banking_root/$owner/$source_root/$contract" "$backoffice_root/src/main/proto/$contract"; then
    printf 'Missing or outdated Backoffice contract: %s (%s)\n' "$contract" "$owner" >&2
    exit 1
  fi
}
compare_contract obs-backoffice-auth src/main/proto obs/backoffice/auth/v1/auth_access.proto
compare_contract obs-corporate-service src/main/proto obs/corporate/v1/client_registry.proto
compare_contract obs-account-service src/main/proto obs/account/v1/account.proto
compare_contract obs-account-service src/main/proto obs/account/v1/backoffice_account.proto
compare_contract obs-auth-service api/src/main/proto obs/auth/v1/auth.proto
compare_contract obs-user-profile-service api/src/main/proto obs/userprofile/v1/user_profile.proto
compare_contract obs-corporate-access-service api/src/main/proto obs/access/v1/access.proto
compare_contract obs-payment-service src/main/proto obs/payment/v1/payment.proto
compare_contract obs-payment-service src/main/proto obs/payment/v1/payment_backoffice.proto
compare_contract obs-anti-fraud-service api/src/main/proto obs/antifraud/v1/risk_control.proto
compare_contract obs-onboarding-service api/src/main/proto obs/onboarding/v1/onboarding.proto
compare_contract obs-report-service src/main/proto obs/report/v1/activity.proto
compare_contract obs-report-service src/main/proto obs/report/v1/operations.proto
compare_contract obs-report-service src/main/proto obs/report/v1/reviews.proto
compare_contract obs-compliance-service api/src/main/proto obs/compliance/v1/compliance.proto
compare_contract obs-template-service api/src/main/proto obs/template/v1/template.proto
compare_contract obs-acquiring-service api/src/main/proto obs/acquiring/v1/acquiring.proto
compare_contract obs-ticket-service src/main/proto obs/ticket/v1/ticket_backoffice.proto
compare_contract obs-signature-matrix-service src/main/proto obs/signature/v1/matrix_administration.proto
compare_contract obs-notification-service src/main/proto obs/notification/v1/notification.proto
printf 'Backoffice protobuf contracts match their owners.\n'
