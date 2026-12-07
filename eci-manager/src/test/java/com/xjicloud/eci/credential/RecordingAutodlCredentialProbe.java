package com.xjicloud.eci.credential;

/**
 * 记录 AutoDL 只读探针调用，CI 不连真云。不是 SUT。
 */
public final class RecordingAutodlCredentialProbe implements AutodlCredentialProbe {

    private int calls;
    private String lastToken;
    private RuntimeException failure;

    @Override
    public void probeToken(String token) {
        calls++;
        lastToken = token;
        if (failure != null) {
            throw failure;
        }
    }

    public int calls() {
        return calls;
    }

    public String lastToken() {
        return lastToken;
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    public void reset() {
        calls = 0;
        lastToken = null;
        failure = null;
    }
}
