package com.nexuspay.user.service;

import java.security.Principal;
import java.util.UUID;

public interface UserIdentity {

    UUID userId(Principal principal);
}
