package com.surnameservers.ssh.domain

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GroupTreePolicyTest {
    private val groups=listOf(
        HostGroup("root","default","Root",null),
        HostGroup("child","default","Child","root"),
        HostGroup("grandchild","default","Grandchild","child"),
        HostGroup("other","default","Other",null),
    )
    @Test fun allowsRootAndUnrelatedBranchMoves() {
        assertTrue(GroupTreePolicy.canMove("grandchild",null,groups))
        assertTrue(GroupTreePolicy.canMove("grandchild","other",groups))
    }
    @Test fun rejectsSelfAndDescendantMoves() {
        assertFalse(GroupTreePolicy.canMove("child","child",groups))
        assertFalse(GroupTreePolicy.canMove("root","grandchild",groups))
    }
    @Test fun rejectsUnknownParent() {
        assertFalse(GroupTreePolicy.canMove("child","missing",groups))
    }
}
