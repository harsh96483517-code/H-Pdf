// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

final class PendingWordSelection {
    private int request;
    private int page = -1;

    int begin(int page) {
        this.page = page;
        return ++request;
    }

    void cancel() {
        request++;
        page = -1;
    }

    void finish(int request) {
        if (this.request == request) {
            page = -1;
        }
    }

    boolean isCurrent(int request) {
        return this.request == request && page >= 0;
    }

    boolean isPending() {
        return page >= 0;
    }

    int page() {
        return page;
    }
}
