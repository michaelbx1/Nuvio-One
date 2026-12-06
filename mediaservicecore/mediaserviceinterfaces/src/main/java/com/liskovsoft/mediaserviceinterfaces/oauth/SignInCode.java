package com.liskovsoft.mediaserviceinterfaces.oauth;

public interface SignInCode {
    String getSignInCode();
    String getSignInUrl();
    default String getVerificationUriComplete() { return null; }
}
