// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.controller.utilities.communicationtest;

import de.mossgrabers.framework.configuration.ISettingsUI;
import de.mossgrabers.framework.controller.AbstractControllerSetup;
import de.mossgrabers.framework.controller.IControlSurface;
import de.mossgrabers.framework.controller.ISetupFactory;
import de.mossgrabers.framework.controller.color.ColorManager;
import de.mossgrabers.framework.controller.valuechanger.TwosComplementValueChanger;
import de.mossgrabers.framework.daw.IHost;
import de.mossgrabers.framework.daw.ModelSetup;
import de.mossgrabers.framework.daw.constants.DeviceID;
import de.mossgrabers.framework.scale.Scales;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;


/**
 * Executes the commands of the test runner on the model.
 *
 * @author Jürgen Moßgraber
 */
public class CommunicationTestSetup extends AbstractControllerSetup<IControlSurface<CommunicationTestConfiguration>, CommunicationTestConfiguration>
{
    private static final int     POLL_INTERVAL = 20;

    private final Optional<Path> exchangeFolder;
    private CommandExchange      commandExchange;
    private volatile boolean     isActive      = true;


    /**
     * Constructor.
     *
     * @param host The DAW host
     * @param factory The factory
     * @param globalSettings The global settings
     * @param documentSettings The document (project) specific settings
     * @param exchangeFolder The folder for exchanging the commands and results with the test runner
     */
    public CommunicationTestSetup (final IHost host, final ISetupFactory factory, final ISettingsUI globalSettings, final ISettingsUI documentSettings, final Optional<Path> exchangeFolder)
    {
        super (factory, host, globalSettings, documentSettings);

        this.exchangeFolder = exchangeFolder;
        this.colorManager = new ColorManager ();
        this.valueChanger = new TwosComplementValueChanger (1024, 8);
        this.configuration = new CommunicationTestConfiguration (host, this.valueChanger);
    }


    /** {@inheritDoc} */
    @Override
    protected void createScales ()
    {
        this.scales = new Scales (this.valueChanger, 0, 128, 128, 1);
        this.scales.setChromatic (true);
    }


    /** {@inheritDoc} */
    @Override
    protected void createModel ()
    {
        final ModelSetup ms = new ModelSetup ();
        ms.enableMainDrumDevice (false);
        ms.setNumDeviceLayers (0);
        ms.setNumDrumPadLayers (0);
        ms.setNumFilterColumnEntries (0);
        ms.setNumResults (0);
        ms.setHasFlatTrackList (true);
        ms.setHasFullFlatTrackList (true);
        ms.enableDevice (DeviceID.FIRST_INSTRUMENT);
        ms.enableDevice (DeviceID.EQ);
        this.model = this.factory.createModel (this.configuration, this.colorManager, this.valueChanger, this.scales, ms);
        // 2 measures with a resolution of 1/16
        this.model.getNoteClip (32, 128);
    }


    /** {@inheritDoc} */
    @Override
    protected void createSurface ()
    {
        // Intentionally empty
    }


    /** {@inheritDoc} */
    @Override
    public void startup ()
    {
        if (this.exchangeFolder.isEmpty ())
            return;

        this.commandExchange = new CommandExchange (this.exchangeFolder.get (), new CommandInterpreter (Map.of ("model", this.model, "configuration", this.configuration)));
        this.host.println ("Communication test uses folder: " + this.exchangeFolder.get ());
        this.poll ();
    }


    /** {@inheritDoc} */
    @Override
    public void exit ()
    {
        this.isActive = false;

        super.exit ();
    }


    private void poll ()
    {
        if (!this.isActive)
            return;

        try
        {
            this.commandExchange.process ();
        }
        catch (final IOException | RuntimeException ex)
        {
            this.host.error ("Could not process test commands.", ex);
        }

        this.host.scheduleTask (this::poll, POLL_INTERVAL);
    }
}
