package com.magiii.televipnext.features.other;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class OneWayContactCheckerTest {

    @Test
    public void classifiesContactStatusesAccurately() {
        assertEquals(OneWayContactChecker.ContactStatus.NOT_APPLICABLE,
                OneWayContactChecker.classifyContactStatus(true, false, false, true, true));
        assertEquals(OneWayContactChecker.ContactStatus.NOT_APPLICABLE,
                OneWayContactChecker.classifyContactStatus(false, true, false, false, false));
        assertEquals(OneWayContactChecker.ContactStatus.NOT_APPLICABLE,
                OneWayContactChecker.classifyContactStatus(false, false, true, true, false));
        assertEquals(OneWayContactChecker.ContactStatus.MUTUAL_CONTACT,
                OneWayContactChecker.classifyContactStatus(false, false, false, true, true));
        assertEquals(OneWayContactChecker.ContactStatus.ONE_WAY_YOU_SAVED,
                OneWayContactChecker.classifyContactStatus(false, false, false, true, false));
        assertEquals(OneWayContactChecker.ContactStatus.NOT_IN_CONTACTS,
                OneWayContactChecker.classifyContactStatus(false, false, false, false, false));
    }
}
