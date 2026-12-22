// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw.data;

import de.mossgrabers.framework.daw.data.IParameterList;
import de.mossgrabers.framework.daw.data.ISpecificDevice;
import de.mossgrabers.framework.daw.data.bank.IDrumPadBank;
import de.mossgrabers.framework.daw.data.bank.ILayerBank;
import de.mossgrabers.framework.daw.data.bank.IParameterBank;
import de.mossgrabers.framework.observer.IValueObserver;
import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.framework.daw.DataSetupEx;
import de.mossgrabers.reaper.framework.daw.data.bank.DrumPadBankImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.LayerBankImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.ParameterBankImpl;

import java.util.Locale;


/**
 * Proxy to the Reaper Cursor device.
 *
 * @author Jürgen Moßgraber
 */
public class SpecificDeviceImpl extends DeviceImpl implements ISpecificDevice
{
    private static final String     NO_PRESET          = "none";
    private static final String     VST3_PRESET_ENDING = ".vstpreset";

    private String                  presetName         = NO_PRESET;
    private boolean                 isWindowOpen;
    private boolean                 isExpanded;
    private final ParameterBankImpl parameterBank;
    private final Processor         processor;
    private final ILayerBank        layerBank;
    private final IDrumPadBank      drumPadBank;
    private final IParameterList    parameterList;
    private int                     lastTouchedParameterIndex;
    private boolean                 isNested           = false;
    private int                     containerSize      = -1;


    /**
     * Constructor.
     *
     * @param dataSetup Some configuration variables
     * @param numSends The number of sends
     * @param numParams The number of parameters
     * @param numListParams The number of parameters to make available in a list
     * @param numDevicesInBank The number of devices
     * @param numDeviceLayers The number of layers
     * @param numDrumPadLayers The number of drum pad layers
     */
    public SpecificDeviceImpl (final DataSetupEx dataSetup, final int numSends, final int numParams, final int numListParams, final int numDevicesInBank, final int numDeviceLayers, final int numDrumPadLayers)
    {
        this (dataSetup, Processor.DEVICE, numSends, numParams, numListParams, numDevicesInBank, numDeviceLayers, numDrumPadLayers);
    }


    /**
     * Constructor.
     *
     * @param dataSetup Some configuration variables
     * @param processor The processor to use for sending parameter updates
     * @param numSends The number of sends
     * @param numParams The number of parameters
     * @param numListParams The number of parameters to make available in a list
     * @param numDevicesInBank The number of devices
     * @param numDeviceLayers The number of layers
     * @param numDrumPadLayers The number of drum pad layers
     */
    public SpecificDeviceImpl (final DataSetupEx dataSetup, final Processor processor, final int numSends, final int numParams, final int numListParams, final int numDevicesInBank, final int numDeviceLayers, final int numDrumPadLayers)
    {
        super (dataSetup, -1);

        this.processor = processor;

        final int checkedNumParams = numParams >= 0 ? numParams : 8;
        final int checkedNumDeviceLayers = numDeviceLayers >= 0 ? numDeviceLayers : 8;
        final int checkedNumDrumPadLayers = numDrumPadLayers >= 0 ? numDrumPadLayers : 16;

        if (checkedNumParams > 0)
            this.parameterBank = new ParameterBankImpl (dataSetup, processor, checkedNumParams, this);
        else
            this.parameterBank = null;

        this.parameterList = new ParameterListImpl (numListParams / 8, this.parameterBank, this);

        // Always empty
        this.layerBank = new LayerBankImpl (dataSetup, checkedNumDeviceLayers);

        // Monitor the drum pad layers of a container device (if any)
        this.drumPadBank = new DrumPadBankImpl (dataSetup, checkedNumDrumPadLayers, numSends);
    }


    /** {@inheritDoc} */
    @Override
    public void enableObservers (final boolean enable)
    {
        this.sender.enableUpdates (Processor.DEVICE, enable);
    }


    /** {@inheritDoc} */
    @Override
    public String getID ()
    {
        return this.getUnpagedParameterName (0);
    }


    /**
     * Get the name of an unpaged parameter.
     *
     * @param index The index of the parameter
     * @return The name
     */
    public String getUnpagedParameterName (final int index)
    {
        if (this.parameterBank == null || this.parameterBank.getItemCount () <= index)
            return "";
        final String name = this.parameterBank.getUnpagedItem (index).getName ();
        return name == null ? "" : name;
    }


    /** {@inheritDoc} */
    @Override
    public String getName (final int limit)
    {
        String n = this.getName ();
        if (n.length () < limit)
            return n;

        final String [] split = n.split (": ");
        if (split.length == 2)
            n = split[1];

        if (n.length () < limit)
            return n;

        return n.substring (0, limit);
    }


    /** {@inheritDoc} */
    @Override
    public String getPresetName ()
    {
        return this.presetName;
    }


    /**
     * Set the name of the selected preset.
     *
     * @param presetName The name, might be null or empty if no preset is selected. Is the full path
     *            for factory presets of VST3 plugins.
     */
    public void setPresetName (final String presetName)
    {
        if (presetName == null || presetName.isBlank ())
        {
            this.presetName = NO_PRESET;
            return;
        }

        String name = presetName;
        if (name.toLowerCase (Locale.US).endsWith (VST3_PRESET_ENDING))
        {
            name = name.substring (0, name.length () - VST3_PRESET_ENDING.length ());
            name = name.substring (Math.max (name.lastIndexOf ('/'), name.lastIndexOf ('\\')) + 1);
        }
        this.presetName = name;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isPlugin ()
    {
        // All are plugins (no native)
        return true;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isExpanded ()
    {
        return this.isExpanded;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isParameterPageSectionVisible ()
    {
        // Not supported
        return true;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isWindowOpen ()
    {
        return this.isWindowOpen;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isNested ()
    {
        return this.isNested;
    }


    /**
     * Set the nested state.
     *
     * @param isNested True if the device is in a container
     */
    public void setNested (final boolean isNested)
    {
        this.isNested = isNested;
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasDrumPads ()
    {
        // Always true to support drum sequencers
        return true;
    }


    /** {@inheritDoc} */
    @Override
    public void addHasDrumPadsObserver (final IValueObserver<Boolean> observer)
    {
        // No drum devices, therefore never fires
    }


    /** {@inheritDoc} */
    @Override
    public void removeHasDrumPadsObserver (final IValueObserver<Boolean> observer)
    {
        // No drum devices, therefore never fires
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasLayers ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasSlots ()
    {
        // The content of a container is available as one slot chain
        return this.containerSize >= 0;
    }


    /**
     * Get the number of devices in the container.
     *
     * @return The number of devices, -1 if the device is not a container
     */
    public int getContainerSize ()
    {
        return this.containerSize;
    }


    /**
     * Set the number of devices in the container.
     *
     * @param containerSize The number of devices, -1 if the device is not a container
     */
    public void setContainerSize (final int containerSize)
    {
        this.containerSize = containerSize;
    }


    /** {@inheritDoc} */
    @Override
    public void toggleEnabledState ()
    {
        if (this.processor == Processor.DEVICE)
            super.toggleEnabledState ();
        else
            this.sender.processBooleanArg (this.processor, "bypass", this.isEnabled ());
    }


    /** {@inheritDoc} */
    @Override
    public void toggleWindowOpen ()
    {
        this.sender.processBooleanArg (this.processor, "window", !this.isWindowOpen);
    }


    /** {@inheritDoc} */
    @Override
    public void toggleExpanded ()
    {
        this.isExpanded = !this.isExpanded;
        this.sender.processBooleanArg (this.processor, "expand", this.isExpanded);
    }


    /** {@inheritDoc} */
    @Override
    public void toggleParameterPageSectionVisible ()
    {
        // Not supported
    }


    /**
     * Set if the UI window displays the FX chain.
     *
     * @param isExpanded True if expanded
     */
    public void setExpanded (final boolean isExpanded)
    {
        this.isExpanded = isExpanded;
    }


    /**
     * Set if the UI window of the device is open.
     *
     * @param isWindowOpen True if open
     */
    public void setWindowOpen (final boolean isWindowOpen)
    {
        this.isWindowOpen = isWindowOpen;
    }


    /**
     * Set the overall number of parameters of the selected device.
     *
     * @param count The number of parameters
     */
    public void setParameterCount (final int count)
    {
        if (this.parameterBank != null)
            this.parameterBank.setItemCount (count);
    }


    /** {@inheritDoc} */
    @Override
    public IParameterBank getParameterBank ()
    {
        return this.parameterBank;
    }


    /** {@inheritDoc} */
    @Override
    public IParameterList getParameterList ()
    {
        return this.parameterList;
    }


    /** {@inheritDoc} */
    @Override
    public ILayerBank getLayerBank ()
    {
        return this.layerBank;
    }


    /** {@inheritDoc} */
    @Override
    public IDrumPadBank getDrumPadBank ()
    {
        return this.drumPadBank;
    }


    /**
     * Set the index of the last touched parameter of the device, if any.
     *
     * @param lastTouchedParameterIndex The parameter index, -1 if non is set
     */
    public void setLastTouchedParameterIndex (final int lastTouchedParameterIndex)
    {
        this.lastTouchedParameterIndex = lastTouchedParameterIndex;
    }


    /**
     * Get the index of the last touched parameter of the device, if any.
     *
     * @return The parameter index, -1 if non is set
     */
    public int getLastTouchedParameterIndex ()
    {
        return this.lastTouchedParameterIndex;
    }
}