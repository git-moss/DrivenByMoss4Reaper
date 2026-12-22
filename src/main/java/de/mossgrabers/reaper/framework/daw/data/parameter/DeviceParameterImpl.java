// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw.data.parameter;

import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.framework.daw.DataSetupEx;


/**
 * A parameter of a device. Tells Reaper when the user has finished editing the value.
 *
 * @author Jürgen Moßgraber
 */
public class DeviceParameterImpl extends ParameterImpl
{
    private boolean isEdited = false;


    /**
     * Constructor.
     *
     * @param dataSetup Some configuration variables
     * @param processor The processor to use for sending updates
     * @param index The index of the parameter
     * @param defaultValue The default value for resetting parameters [0..1]
     */
    public DeviceParameterImpl (final DataSetupEx dataSetup, final Processor processor, final int index, final double defaultValue)
    {
        super (dataSetup, processor, index, defaultValue);
    }


    /** {@inheritDoc} */
    @Override
    public void touchValue (final boolean isBeingTouched)
    {
        super.touchValue (isBeingTouched);

        // There is no edit to finish if the knob was only touched but not moved
        if (!isBeingTouched && this.isEdited)
            this.sendPositionedItemOSC ("touch", false);
        this.isEdited = false;
    }


    /** {@inheritDoc} */
    @Override
    protected void sendValue ()
    {
        this.isEdited = true;
        super.sendValue ();
    }
}
