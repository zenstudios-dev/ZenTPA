package me.maybeizen.zentpa;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import me.maybeizen.zentpa.integration.Integrations;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

class IntegrationAbsenceTest {
  @Test
  void optionalDependenciesCanBeAbsentAndCleanupIsIdempotent() {
    Plugin plugin = mock(Plugin.class);
    Server server = mock(Server.class);
    PluginManager manager = mock(PluginManager.class);
    when(plugin.getServer()).thenReturn(server);
    when(server.getPluginManager()).thenReturn(manager);
    Integrations integrations = new Integrations(plugin);
    integrations.refreshEconomy();
    integrations.registerPlaceholders((id, key) -> "unused");
    assertNull(integrations.economy());
    integrations.close();
    integrations.close();
    verify(manager).isPluginEnabled("Vault");
    verify(manager).isPluginEnabled("PlaceholderAPI");
    verifyNoMoreInteractions(manager);
  }
}
