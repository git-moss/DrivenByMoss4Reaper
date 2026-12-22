// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.controller.utilities.communicationtest;

import de.mossgrabers.framework.controller.DefaultControllerDefinition;

import java.util.UUID;


/**
 * Definition class for the communication test.
 *
 * @author Jürgen Moßgraber
 */
public class CommunicationTestDefinition extends DefaultControllerDefinition
{
    private static final UUID EXTENSION_ID = UUID.fromString ("5E0C2C0B-6A53-4B7C-9B53-0C6E6F6E2B41");


    /**
     * Constructor.
     */
    public CommunicationTestDefinition ()
    {
        super (EXTENSION_ID, "Communication Test", "Utilities", 0, 0);
    }
}
