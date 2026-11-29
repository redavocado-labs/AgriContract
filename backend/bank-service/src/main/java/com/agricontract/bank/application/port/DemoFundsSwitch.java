package com.agricontract.bank.application.port;

/**
 * D122, bank design §3.6: the demo-only "this user has run out of money" switch. The mock keeps no account balance, so
 * this is how a lock can be answered INSUFFICIENT_BALANCE in the demo. Outside the demo profile the wiring always
 * answers false and refuses to set it.
 */
public interface DemoFundsSwitch {

    boolean isInsufficient(String userId);

    /** Turns the switch on or off for the user; setting the current value again changes nothing. */
    void set(String userId, boolean insufficient);
}
