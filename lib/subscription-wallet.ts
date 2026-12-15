export function subscriptionWallet(user?: { verifiedCredentials?: readonly { address?: string | null }[] } | null) {
  return user?.verifiedCredentials?.find(credential => credential.address)?.address ?? undefined;
}
