# Forge 1.20.1 algorithm switch regression (#216)

Use a fresh `runs/forge` directory with no shader pack. Start the client with
`./gradlew :forge:runClient -Pminecraft_version_config=1.20.1`.
If the mod requests a restart for the OpenGL override, run the same command
again with the generated config.

1. Before entering a world, open Super Resolution settings. Select a supported
   upscaler different from the configured one and apply. Reopen settings and
   check that the selected algorithm is still active.
2. Enter a world and move the camera. Check that the world renders with the
   selected algorithm. Switch to a different supported upscaler, apply, and
   verify the new selection persists and the view continues updating.
3. In `runs/forge/logs/latest.log`, check for `Initializing algorithm` with each
   selected name in order. Neither switch should log a null pointer at
   `previous.destroy()`, a rollback, or repeated `None algorithm is unavailable`
   warnings after success.

To check the lifecycle in a debugger, break after the candidate is assigned
in the OpenGL path of `createAlgorithm`. On first creation, verify that
`previous` is null and the initialized candidate stays current. On replacement,
verify that the previous instance is destroyed once. Both calls must update
the cached screen dimensions and return true.
