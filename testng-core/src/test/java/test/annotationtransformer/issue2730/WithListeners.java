package test.annotationtransformer.issue2730;

import org.testng.annotations.Listeners;

@Listeners(NoOpListener.class)
public interface WithListeners {}
