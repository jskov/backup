package dk.mada.backup.gpg;

import dk.mada.backup.types.GpgId;
import java.util.Map;

/**
 * The information to make a GPG encrypted stream.
 *
 * @param recipientKeyId  the key id
 * @param gpgEnvOverrides environment overrides
 */
public record GpgStreamInfo(GpgId recipientKeyId, Map<String, String> gpgEnvOverrides) {}
