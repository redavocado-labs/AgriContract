package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.dto.UserProfileResponse;

public interface UpdateMyProfileUseCase {
    UserProfileResponse execute(UpdateMyProfileCommand command);
}
