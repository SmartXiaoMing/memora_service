package com.voicethink.api.model;

import java.util.List;

public class AudioStatusAllResponse {
    private List<UserAudioStatus> users;
    private List<DailyUploadStats> weeklyStats;

    public List<UserAudioStatus> getUsers() {
        return users;
    }

    public void setUsers(List<UserAudioStatus> users) {
        this.users = users;
    }

    public List<DailyUploadStats> getWeeklyStats() {
        return weeklyStats;
    }

    public void setWeeklyStats(List<DailyUploadStats> weeklyStats) {
        this.weeklyStats = weeklyStats;
    }
}


