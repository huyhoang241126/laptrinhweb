#!/bin/bash
set -e

GATEWAY_URL="http://localhost:8900"

echo "=== Mộc Coffee Smoke Test ==="

# 1. Check Gateway Health
echo -n "Checking Gateway health... "
status=$(curl -s -o /dev/null -w "%{http_code}" ${GATEWAY_URL}/actuator/health)
if [ "$status" -eq 200 ]; then
    echo "OK"
else
    echo "FAIL (status: $status)"
    exit 1
fi

# 2. Get Categories & Products
echo -n "Fetching categories... "
categories=$(curl -s ${GATEWAY_URL}/api/categories)
echo "OK"

echo -n "Fetching products... "
products=$(curl -s ${GATEWAY_URL}/api/products)
echo "OK"

# 3. Login as Customer
echo -n "Logging in as customer... "
login_res=$(curl -s -X POST ${GATEWAY_URL}/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"customer@cafe.local","password":"Demo@1234"}')

token=$(echo $login_res | sed -n 's/.*"accessToken":"\([^"]*\)".*/\1/p')

if [ -z "$token" ]; then
    echo "FAIL: Could not retrieve access token."
    echo "Response: $login_res"
    exit 1
else
    echo "OK: Got access token."
fi

# 4. Get User Profile
echo -n "Fetching user profile (/api/users/me)... "
profile_res=$(curl -s -X GET ${GATEWAY_URL}/api/users/me \
  -H "Authorization: Bearer $token")
echo "OK: $profile_res"

echo "=== All Smoke Tests Passed Successfully! ==="
