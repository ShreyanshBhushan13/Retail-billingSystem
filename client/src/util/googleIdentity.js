let configuredClientId = null;
let currentCredentialHandler = null;

export const renderGoogleIdentityButton = (element, clientId, onCredential, options) => {
  currentCredentialHandler = onCredential;
  const googleIdentity = window.google?.accounts?.id;
  if (!googleIdentity || !element) return false;

  if (configuredClientId !== clientId) {
    googleIdentity.initialize({
      client_id: clientId,
      callback: (response) => currentCredentialHandler?.(response),
    });
    configuredClientId = clientId;
  }

  element.innerHTML = "";
  googleIdentity.renderButton(element, options);
  return true;
};
