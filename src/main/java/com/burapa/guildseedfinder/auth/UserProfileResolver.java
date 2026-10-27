package com.burapa.guildseedfinder.auth;

public interface UserProfileResolver {
    UserProfile requireActive(String uid);
}
