package model;

/**
 * Represents a folder that organizes notes for a specific user.
 */
public class Folder {
    private int id;
    private String name;
    private transient int userId;

    public Folder() {
    }

    public Folder(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public Folder(int id, String name, int userId) {
        this.id = id;
        this.name = name;
        this.userId = userId;
    }

    public Folder(String name) {
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    @Override
    public String toString() {
        return name;
    }
}
