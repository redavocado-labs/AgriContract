package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.vo.ConsentCode;

/** The consent wordings of design §12, loaded verbatim. */
public interface ConsentStatements {

    /** The version in force. */
    ConsentStatement active(ConsentCode code);
}
