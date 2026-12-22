// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw;

import de.mossgrabers.framework.daw.IMixer;
import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.framework.Actions;


/**
 * Implementation of the Mixer object.
 *
 * @author Jürgen Moßgraber
 */
public class MixerImpl extends BaseImpl implements IMixer
{
    private boolean isDeviceSectionVisible    = false;
    private boolean isSendSectionVisible      = false;
    private boolean isParameterSectionVisible = false;


    /**
     * Constructor
     *
     * @param dataSetup Some configuration variables
     */
    public MixerImpl (final DataSetupEx dataSetup)
    {
        super (dataSetup);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isClipLauncherSectionVisible ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleClipLauncherSectionVisibility ()
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public boolean isCrossFadeSectionVisible ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleCrossFadeSectionVisibility ()
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public boolean isDeviceSectionVisible ()
    {
        return this.isDeviceSectionVisible;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleDeviceSectionVisibility ()
    {
        this.invokeAction (Actions.TOGGLE_FX_INSERTS);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isIoSectionVisible ()
    {
        // See toggleIoSectionVisibility
        return this.isParameterSectionVisible;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleIoSectionVisibility ()
    {
        // No IO section in the mixer available but use for 'FX Parameters'
        this.invokeAction (Actions.TOGGLE_FX_PARAMETERS);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isMeterSectionVisible ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleMeterSectionVisibility ()
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public boolean isSendSectionVisible ()
    {
        return this.isSendSectionVisible;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleSendsSectionVisibility ()
    {
        this.invokeAction (Actions.TOGGLE_FX_SENDS);
    }


    /**
     * Set the visibility state of the device section.
     *
     * @param isVisible True if visible
     */
    public void setDeviceSectionVisibleState (final boolean isVisible)
    {
        this.isDeviceSectionVisible = isVisible;
    }


    /**
     * Set the visibility state of the sends section.
     *
     * @param isVisible True if visible
     */
    public void setSendSectionVisibleState (final boolean isVisible)
    {
        this.isSendSectionVisible = isVisible;
    }


    /**
     * Set the visibility state of the FX parameters section.
     *
     * @param isVisible True if visible
     */
    public void setParameterSectionVisibleState (final boolean isVisible)
    {
        this.isParameterSectionVisible = isVisible;
    }


    /** {@inheritDoc} */
    @Override
    protected Processor getProcessor ()
    {
        return Processor.ACTION;
    }
}