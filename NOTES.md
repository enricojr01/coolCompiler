# ABOUT

Just a collection of random stuff I learn while working on this project because
my dumb ass will forget this stuff at some point, and I'd like to not have to
fumble around in the dark if I ever take a break and come back. Latest notes are
at the top.

### Note

There is a big difference between the parsing / being recursive and the final MIPS assembly code being recursive.

Consider the Cool `let` statement and if it were deeply nested within a method like so:

```cool
class Main {
    main(): Int {
        let (a: Int in (
            let b: Int in (
                let c: Int in (
                    ...
        ))))
    };
};
```

The official compiler will make use of registers `$s1` to `$s6` to store the variables and switch to pushing
onto the stack once those are exhausted.

When trying to figure out how to write the code generator for this expression I feel like the recursive nature of the visitor
pattern I'm employing bleeds into my understanding of the assembly itself, but I feel a breakthrough came with this realization - 
just because the parsing and semantic analyzing occur recursively does not mean the assembly is executing recursively.

Seems trite, but I have been staring at this codebase for several months now and am still not done with it >_<

I'm pretty sure at this point that I can solve this problem by just pushing all the variables introduced by `let` onto the stack and
"lifting" them into the `MipsFunctionObj` that the Visitor is tracking at that moment. 


### At what points during execution is it important to restore self (i.e. `move $a0 $s0`)?
Whenever I look at certain Cool methods translated to MIPS I spot a certain pattern:

```MIPS
Main_init:
	addiu	$sp $sp -12
	sw	$fp 12($sp)
	sw	$s0 8($sp)
	sw	$ra 4($sp)
	addiu	$fp $sp 4
	# --------here
	move	$s0 $a0
	jal	IO_init
	la	$a0 int_const0
	sw	$a0 12($s0)
	la	$a0 int_const1
	sw	$a0 16($s0)
	move	$a0 $s0
	# --------and here
	lw	$fp 12($sp)
	lw	$s0 8($sp)
	lw	$ra 4($sp)
	addiu	$sp $sp 12
	jr	$ra	
```

Specifically that combination of `move $s0 $a0` bookended by `move $a0 $s0`. I know that
on entry `$a0` holds `self` (i.e. the class owning the method being executed), and that it is set aside 
in `$s0` so that initialization code (for attributes and such) can act on it but how often is it relevant really?

I'm struggling to figure out exactly what part of my code generator ought to be responsible for generating this
bit of code here because it seems that not every compiled method will bother doing this and I can't tell why.

The above bit of code has it, but the code in this next snippet does not:

```
Main.addByFunction:
	addiu	$sp $sp -16
	sw	$fp 16($sp)
	sw	$s0 12($sp)
	sw	$ra 8($sp)
	addiu	$fp $sp 4
	# this next line does not have a corresponding `move $a0 $s0`
	move	$s0 $a0
	lw	$s1 24($fp)
	lw	$a0 20($fp)
	jal	Object.copy
	lw	$t2 12($a0)
	lw	$t1 12($s1)
	add	$t1 $t1 $t2
	sw	$t1 12($a0)
	move	$s1 $a0
	lw	$a0 16($fp)
	jal	Object.copy
	lw	$t2 12($a0)
	lw	$t1 12($s1)
	add	$t1 $t1 $t2
	sw	$t1 12($a0)
	lw	$fp 16($sp)
	lw	$s0 12($sp)
	lw	$ra 8($sp)
	addiu	$sp $sp 28
	jr	$ra
```

Does it have something to do with the operations in question? 

### Variable resolution
I've decided to (re)start by working on the smallest expressions possible in the language:
literals and identifiers.

Literals are turned into MIPS in the following manner: first a const is created 
(assuming that we're talking about Int and String), then the address of the const is loaded
into `$a0` and Object.copy is called. Object.copy places the address of the newly created object
into `$a0`, in keeping with the "stack discipline" outlined in the notes (all results kept 
in `$a0`, including the reference to `self`).

Identifiers are resolved differently - if they're attributes, we need to offset the self 
object in `$a0` to get the value (it will have already been filled in via the `_init` method).

If the identifier has been introduced via `let` then each identifier is initialized the same way
literals are, and then pushed onto the stack. This is repeated for any nested `let` statements. The
official compiler seems to make use of `$s1` to `$s7` as temporary registers for the addressees of
initialized objects, but I think I can just push them straight to stack immediately after they've been
initialized to get hte same effect without having to worry about running out of registers.

### The object model!
Can't believe I didn't realize this at first - the lectures showed code generation
samples for straight 32-bit values, but there's a whole Object model employed
by the runtime that needs to be taken into account!

Adding two numbers (likewise subtracting, multiplying, dividing) operates on Int 
_objects_ that need to be loaded, copied, and referenced when performing 
operations! That clears up a bunch of issues I was having trouble understanding.

I also can't believe I didn't realize that since I had the official `coolc` reference
compiler via the course appliance I could just compile little snippets of Cool
code to verify how the generated assembly is supposed to look! The code samples
that I was originally relying on were all bigger, more complex programs with lots
to unpack and that was just getting in the way of me figuring things out.

By doing this I can break the bigger problems down into smaller problems.

### "Templates"
Annotated example of `Main.main` from `hello_world.s`

```

	.word	-1
Main_protObj:
    # offset 0 (class tag)
	.word	2              
	
	# offset 4 (object size, in words)
	.word	3               
	
	# offset 8 (pointer to dispatch table)
	.word	Main_dispTab

Main_dispTab:
    # offset 0
	.word	Object.abort
	
	# offset 4
	.word	Object.type_name
	
	# offset 8
	.word	Object.copy
	
	# offset 12
	.word	IO.out_string
	
	# offset ....
	.word	IO.out_int
	
	.word	IO.in_string
	.word	IO.in_int
	.word	Main.main

Main.main:
    # add empty space for a new frame on the stack
    # remember that the stack grows _downwards_
	addiu	$sp $sp -12
	
	# store current frame pointer a the top of the new frame
	sw	$fp 12($sp)
	
	# store the current value of `self` after the frame pointer
	sw	$s0 8($sp)
	
	# store the return address (set by `jal`) after `self`
	sw	$ra 4($sp)
	
	# set $fp to point to the $ra on the stack, marking the beginning of a new frame
	addiu	$fp $sp 4
	
	# move current value of self (set by caller in $a0) into $s0, presumably to
	# set it aside because we're going to use $a0 for stack shit
	move	$s0 $a0
	
	# since main consists of a single function call to out_string we dispatch here
	# first load the (last?) argument into $a0
	la	$a0 str_const0
	
	# then push it onto the stack
	sw	$a0 0($sp)
	
	# increment stack pointer 
	addiu	$sp $sp -4
	
	# move `self` back into $a0
	move	$a0 $s0

    # presumably this is where the dispatch begins?
    # check to see if $a0 is void (32-bit int 0), if its not it jumps to label0
	bne	$a0 $zero label0
	
	# if $a0 is void, we load the filename into $a0
	la	$a0 str_const1
	
	# not sure exactly what this is for
	li	$t1 1
	
	# _dispatch_abort halts the program and displays a runtime error message
	jal	_dispatch_abort
	
label0:
    # remember that $a0 is `self` in this case
    # this loads the dispatch table for self (Main)
	lw	$t1 8($a0)
	
	# this loads the address of the function to be called (IO.out_string)
	lw	$t1 12($t1)
	
	# this jumps to the function, i.e. calling it and setting $ra
	# remember that the arguments have already been pushed to the stack.
	# also remember that arguments should be pushed onto the stack last-first
	jalr		$t1
	
	# restores the old $fp
	lw	$fp 12($sp)
	
	# restores the old `self`
	lw	$s0 8($sp)
	
	# restores return address
	lw	$ra 4($sp)
	
	# pops the frame off the stack
	addiu	$sp $sp 12
	
	# returns to caller
	jr	$ra	
	
```

So if I'm to, as Peter put it, create templates for everything and fill them in 
where exactly should the template for dispatch begin? Looking at everything maybe
it should begin where the initial `move $s0 $a0` call occurs, saving the current
value of self into `$s0` so we can use `$a0` for other things.

Should the `move` call be a part of the method dispatch itself or remain as part
of the function body?

### Translating Cool operations to MIPS Assembly
Code generation has been kicking my ass the past few weeks but I think I'm making
progress. I need to figure out how to do the following in MIPS assembly:

- object instantiation (i.e. `new Foo`)
- variable assignment (i.e. `let bar <- in {...}`)
- method lookup and dispatch (i.e. `Foo.bar()` translates to what exactly in 
  MIPS?)

I get the theory just fine, and I think I've managed to get the data section of
the MIPS output correct, it's the rest of the process that I haven't quite
figured out yet.

I'm going to focus on a single file and its compiled output and try and work
backwards from there. I'm sorta confident in my understanding of the runtime so
I'm focusing on this one file to help cut down on the noise. 

#### Some random notes:
In the current setup $a0 is the accumulator and holds the result of a 
computation as well as any 'self' passed in as an argument

$s0 on the other hand holds the _current_ value of self, i.e. the self that is 
being operated on.

Method dispatch isn't as straightforward as calling the label specified in mips,
it works like so: 

This line from book_list.cl...
```
(new Book).initBook("Compilers, Principles, Techniques, and Tools",
                    "Aho, Sethi, and Ullman")
```

...will become this in MIPS assembly
```
# load "Compilers, ...." into $a0 and push onto the stack
la	$a0 str_const7
sw	$a0 0($sp)
addiu	$sp $sp -4

# Load "Aho, Sethi, ..." into $a0 and push onto the stack
la	$a0 str_const8
sw	$a0 0($sp)
addiu	$sp $sp -4

# Load address of Book_protObj into $a0 and call Object.copy
# i.e. Object.copy(Book_protObj)
la	$a0 Book_protObj
jal	Object.copy

# Object.copy leaves the empty Book object in $a0, which we then pass
# into Book_init
jal	Book_init
# if $a0 is 0 (void/null) we abort but that code is omitted for brevity
bne	$a0 $zero label0
...
label0:
    # this gets you the address of Book_dispTab 
	lw	$t1 8($a0)
	# this gets you Book.initbook
	lw	$t1 28($t1)
	# this jumps into Book.initBook
	jalr		$t1
```

A couple problems I see off the top of my head - the code generator needs to
be aware of the size of the object in words (which mine sort of is) and then
arguments need to be pushed in the correct order onto the stack such that the
last argument is at the top

Then the callee code needs to be aware that the arguments are at a certain 
offset from the frame pointer $fp (which is sort of the case already because 
functions know how many arguments to expect).

Then I just have to make sure that the frame pointer points at the right place,
the notes say it should always be pointing at the return address on the stack,
which in this setup is 4 bytes BEFORE the current value of $sp which is the
next empty byte. Lots to remember!

After every call to Object.copy there's always a `bne` that either aborts the
program or continues execution under a different label.

Maybe I should start with `hello_world.s` instead? Fewer moving parts to get 
right. Then move up to something slightly harder (assuming I can find something
slightly harder).

### Least Common Ancestor

Need to write a proper implmentation of the least common ancestor algorithm, I'm
going to use the simplest one I've found - it involves tracking the depth of
each node, traversing the tree until you're comparing nodes at equal depth before
traversing up the tree until you find a common ancestor.

I'm also making an effort to write better commit messages because boy does it 
suck forgetting why you did things.

### Debugging tree structures

I'm having some difficulty debugging the TypeChecker when used on larger .cl
files. Turns out that passing the CoolBaseNode isn't enough when it's the Java
runtime itself panicking - I won't get the line number or column number unless
I catch the exceptions myself, and it's too late to wrap everything in 
try/except.

I will go back and copy the method I used in the printers and just print the
tree structure as it's traversed. It's not the _easiest_ change, but the one
that has the smallest impact on the existing code, which in some ways does make
it the easiest.

### Even more type checking bullshit

So CoolClass needs to return a computed type like everything else despite 
actually being the type itself. This is some metaphysical bullshit right here.

### More type checking bullshit

So now that I'm working on the TypeChecker I'm noticing that there are quite a
few holes in my implementation. 

On the one hand it was a good idea to have classes to reperesent each of a Cool
program's constructs, but on the other I didn't go far enough in the beginning.

I anticipated this would happen and designed stuff to be as "open" as possible,
using getters/setters for everything as opposed to making assumptions about
what should go into a constructor, because I really couldn't see too far ahead.

But as a result I'm seeing that I could use convenience methods to make creating
things like the builtin classes and their methods a bit less cumbersome. So 
that's what I'll be working on next.

I also noticed that the visitor ended up needing methods that I opted to leave out 
in the beginning. I guess if you're going to represent every single construct in
a program with a Java class you should go all the way with the subsequent
visitor as well.

As an example, I initially didn't write visitor methods for the constants, 
i.e. CoolInteger, etc, because right up through the SymbolTable I didn't really
do anything with them. But now that I'm writing the type checker I find that 
_everything_ has to have a type attached or else you can't type check properly.

Ultimately it's not too big a deal to add it this late in development, its just
another thing to think about in the future if I ever do this again.

### Type checking bullshit

- "Object" should be added to the symbol table.
- `self` and `SELF_TYPE` need to be added to the symbol table, each pointing to
their respective classes.
- I have added empty CoolClasses to stand in for the built-in classes, but now I
need to add the methods they provide so their implementations need to be fleshed
out.

### method and symbol resolution pt N

I ended up tearing apart the old ClassTreeBuilder and SymbolTableBuilder classes
as they were becoming too big to debug efficiently. I've split them into several
smaller classes:

`ClassTreeBuilder` has become `ClassTreeSetup`, `ClassTreeLinker`, 
`ClassTreeBuilder`, and `ClassTreePrinter`.

`SymbolTableBuilder` has become `SymbolTableLinker` and `SymbolTableBuilder`

`ClassTreeSetup` handles inserting instances of the `CoolBuiltInTypes`. It sets
the root `Object` instance, and sets parent/child relationships on the remaining
built-in types. It then adds these new classes into the `CoolProgram.classes`
ArrayList for the next step.

`ClassTreeLinker` handles setting parent/child on each of the non-builtin 
classes, including adding the classes to their respective `CoolClass.children`
ArrayLists.

`ClassTreeBuilder` handles enforcing the inheritance rules, just like before.

`ClassTreePrinter` prints out the class tree to make debugging easier.

`SymbolTableLinker` is responsible for creating and linking the symbol tables
from the root on downards. The symbol tables are empty at this point to keep 
things simple.

`SymbolTableBuilder` is responsible for populating the symbol tables and has
basically been rewritten from scratch. 

`SymbolTablePrinter` hasn't changed and only prints out the Symbol Tables.

### Solution: method and symbol resolution (summary)

Now that I've actually solved the problem I can step back and document it 
properly for posterity.

When I went to implement Type Checking according to the manual I discovered that
I'd overlooked a very important detail - that method / symbol resolution should
travel up the class tree, from child to parent, before checking the global
symbol table.

The heart of the issue was the way I had been building the AST - All the 
`CoolClass` nodes were simply children of `CoolProgram`, and all siblings with
one another despite there being a clear hierarchy established.

TO paraphrase the manual - `Object` is the top-level class and all others 
inherit from it implicitly. If a `CoolClass` does not specify a parent class, it 
automatically inherits from `Object`.

The builtin classes `IO`, `String', `Int`, and `Bool` all inherit from `Object`
by definition.

Of the builtins, you are only allowed to inherit from `IO`. None of the builtins
can be overridden (redefined).

Finally, only single inheritance is allowed, i.e. classes can only have one 
parent.

With all this in mind you can trace a path from any class back to object, and we
can clearly see that the classes within a Cool program form a tree, in which each
node has a single parent, and 0 or more children.

So in addition to the CoolProgram itself being parsed into a tree structure 
whose nodes follow the structure laid out by the parser/grammar, the classes 
themselves also form a "subtree" within the CoolProgram that follows the 
hierarchy of the defined classes.

I thought this would be a harder problem to solve, but I ended up making far
fewer changes than I anticipated.

First, I refactored the classes in `coollang.ast.builtins` to inherit from a new
parent class called `CoolBuiltInType`. This enabled me to exclude them from
any iteration through a simple `!(x instanceof CoolBuiltInType)` check.

`CoolBuiltInType` was given a constructor that took a `CoolClass` as an argument,
and set that as the parent. This is to allow the setting of a root node as
parent for each of the builtins, as defined by spec.

I then added a proper `children` field to the CoolClass. Alongside the existing 
`parent` field, `CoolClass` is now a proper N-tree node.

Next, I added a `root` field to CoolProgram, with type `CoolClass` and this set
in place the foundation of a proper Class Tree.

Next, the `ClassTreeAnalyzer.visitCoolProgram` function was modified to do a few
new things:

First, the `CoolProgram.root` was set to a blank `CoolObjectType` instance.

Second, the new builtins were added to the initial `CoolProgram` classList. Each
one had its parent.

Third, as `visitCoolProgram` iterates through the full list of classes in `cp` it
sets `cc.parent` to the appropriate class, if `cc.parentName() != null`. If 
`cc.parentName == null` then `cc.parent` is set to `cp.getRoot()`. In both cases
`cc` is added to either the `parent` class' `children` or the root's `children`
thus forming the class tree.

Finally, `ClassTreePrinter` iterates through the tree in a depth-first fashion
printing out the nodes so I can verify that everything is correct.

All that's left to do is to write tests to guard against regressions and I can
finally move on to the next task.


### Problem: method and symbol resolution ... pt3

I come back to it and realize the classes are ALREADY nested by virture of the 
CoolClass.parent field. The ClassTreeAnalyzer sets everything up and I would
probably just have to adjust the SymbolTableBuilder to follow classes down.

But CoolClass only has a "parent" field, and not a "children" field, maybe I
should change that.

When you have only the "parent" field you can't traverse down the tree only
back up

### Problem: method and symbol resolution ... pt2

Nesting the classes inside one another won't work in my setup because of how
tightly the AST follows the structure of the program.

And the symbol tables themselves are separate attributes within the class and
I don't know how to make them "aware" of the class they're in such that they
can follow the class hierarchy.

It's also just not a good idea to do that since these components ought to be 
separate as part of good design.

### Problem: method and symbol resolution needs to respect the class hierarchy

So right now there is a symbol table on the CoolProgram, CoolClass, CoolMethod, 
and CoolExpr classes. Because the hierarchy of the AST is already naturally
aligned with the scope rules, this was the simplest & easiest way to model that.

But this didn't take into account the class hierarchy, in which children inherit
the attributes and methods of the parent.

I'm brainstorming a solution to this, and it seems the simplest way to get what
I want is to actually nest the classes in one another such that:

```
CoolProgram
    CoolClass
        CoolMethod
    CoolClass
        CoolMethod
        CoolMethod
    CoolClass
        CoolMethod
```

becomes something like:

```
CoolProgram
    CoolClass
        CoolClass
            CoolMethod
    CoolClass
        CoolClass
            CoolClass        
```

But I don't know right now if this would break scope rules later down the line.

Method and symbol resolution need to follow the class hierarchy before checking
the global symbol table, and I don't quite know how to get that with the setup I
have here.

I'm sure its ultimately a simple solution I just can't think of it right now.

### Linking the chain

With symbols right now I have it set up such that only the nodes that actually 
introduce symbols will have a symbol table, and each one is chained to the one
higher up in the program.

My concern is that this won't work for deeply nested expressions like `let` and
`case`.

Theoretically they can show up anywhere an expression is allowed, which is a lot
of places right now, and I'm not sure I completely capture that when recursing
deep into a tree.

### Type Environments

Capture type information about the FREE VARIABLES in the program. Only worry
about the FREE ones for now and we can use them to derive the types of expressions
later.

### Interface Consistency

So I realize I haven't been perfectly consistent with interfaces across the
various AST nodes and the supporting data structures like SymbolTable, etc.

I'd like to fix that at some point, so I'm going to keep a list:

The AST nodes will either use .getName() or .getIdentifier() to retrieve a
CoolIdentifier. I don't know which to standardize around honestly.

SymbolTable has a .hasSymbol() and a .getSymbol() method but only a 
.getParent() method and checks are done with `s.getParent() == null`, this 
strikes me as a bit inconsistent.

### AstVisitor

I realized at some point that it would be better to have a visitor specifically
for the AST, one that would stand alongside the Cool Visitor class provided by
ANTLR.

So I've rigged one up, and I am using it to generate the symbol tables. It 
basically modifies the AST in-place, which I'm sure won't come back to bite me
later.

I think this design is much cleaner and more in line with the idea that 
compilers are just tree-parsers.

Now back to type checking.

### Design Issues

The further along I get the more I question my earlier design choices. Since I'm
not under any time pressure I'd like to take some time to revisit the way I'm
handling the inheritance tree and symbol tables.

For one, I placed a "parent" field on the CoolClass, meant to hold a reference
to another CoolClass. I'm not currently using it, but I'm thinking that maybe
I should start.

Another thought I had was to maybe consider basing future work off of the
inheritance tree because my intuition tells me that it might be easier to work
with compared to the AST. The classes are already organized in the correct 
hierarchy making it easier to traverse properly. It's also a lot easier to 
traverse because it's a proper tree and not a loose collection of objects. 

If I go the second option, I would probably rig up another class that will
walk the tree and fill out symbol tables and such, because right now that
functionality is haphazardly placed into the AstBuilder, and I feel like that's
a bad idea, even if it does work.

By doing this, there will be a nice natural flow of data from one object to
another:

- input file is fed to the lexer,
- lexer output is converted to a token stream
- token stream fed to a parser
- parser output fed to AstBuilder
- AstBuilder output fed to ClassTreeBuilder, currently housed under the 
  SemanticAnalyzer class, but I'd like it to be standalone for consistency's
  sake.

And finally, ClassTreeBuilder outputs a ClassTree, which will be passed into 
future components for processing.

### Type Checking Notes
The notes call for 3 "type environments" that each store mappings from some
entity to their types, for the purposes of type inference.

O - maps object ids to types
M - maps methods to types
C - is the current class, for the purposes of the SELF_TYPE

Each type environment is passed down the tree, from parent to child. They are
like symbol tables but for types. I am not sure if I should be creating something
that stands alongside a symbol table, or modifying the symbol table to include
a type.

Seems like the big difference is that whereas the symbol table is used to 
determine scope, the type environment determines type. I guess in that sense 
it's probably OK that they're separate objects.

### Reusing the Visitor Interface 
So the AstBuilder class at this point does two things - it builds out the AST
and while traversing builds up the symbol tables at each scope.

Next up on the list of things to do is to start building out the type checking
mechanism and I see two ways forward - shove this functionality into the 
AstBuilder class somehow, or create another mechanism that goes around and
modifies the AST with type data.

The first one seems sensible but I'm against shoving too much functionality
into the AstBuilder, I'm pretty sure I need the symbol table complete to do 
type checking.

Second option is my preferred, but the visitor interface functions take in rule 
contexts and returns `CoolBaseNode`. I could always take CoolBaseNode and make it
a subclass of ANTLR's rule contexts but that seems like a bad hack. There's also
nothing stopping me from modifying the CoolBaseNode passed into each function and
returning it again, or even just returning null, but that also seems like a bad
hack.

I suppose I'll re-watch the sections on type checking to see if there's something
I missed.

### Do Let and Case Create Their Own Scopes? 
It kinda makes sense that they would. But I think I'm already in a position to
handle that since `CoolExpr` is the base class for all expressions including
`CoolLet` and `CoolCase`. 

### Symbol Tables pt. N
Thank goodness for Discord, I asked about building the symbol table in one of
the channels I'm in, and one of the guys there mentioned being able to use
the visitor pattern to get it done.

To quote, "compilers are basically tree traversal machines".

Look at how nicely this all falls into place:

I have a Visitor interface generated by ANTLR4.

I have an AstBuilder class that implements the visitor interface to generate
an AST for a program

Completely independently, I figured out that I should put symbol tables on the 
AST nodes.

But within the `expr` only `let` and `case` expressions introduce new symbols but
the rule is recursive so you basically need to walk the AST to build up the
symbol tables.

So the solution is to rig up the AstBuilder to also take care of the symbol 
tables!

To make it easier to fetch them from symbol tables I added one to the base
`CoolExpr`, with getter / setter and the plan is to just check at the top-level
`visitMethodDefinition()` call to see if there are any symbol tables in the
result of `visitExpression()` and just pull those up into the `CoolMethod`
symbol table. 

The end result is that `CoolProgram`, `CoolClass`, and `CoolMethod` each have
a symbol table that is also correctly scoped. I suppose that I would need a way
to resolve identifiers, but I don't think that'd be too hard to figure out.

(A stack might work - push the symbols onto a stack and then just iterate through
it or something).

### Rebuilding the Symbol Table Builder

Since I changed the inheritance graph to an actual tree (and renamed it to 
ClassTree) I now have to re-do the SymbolTable builder.

For one I need to decide if I want to stick to the original plan of "injecting"
the symbol tables into the AST, or if I want to build off my new class tree.

### Revisiting the Inheritance Graph

So the adjacency list ended up not working out due to me adding Symbol Tables
to some of the base classes.

In doing so, I inadvertently imposed the requirement that we be able to traverse
backwards through a graph from "leaf" to root. The initial implementation was
basically one-way, and worked fine initially, but I could not find a clean way
to perform the "reverse" operation - that is, given a node on the graph trace
a path back to the "root". The adjacency list was a 
`HashMap<CoolIdentifier, LinkedList<CoolClass>>` and the neighbors for any given
identifier were considered "equal" when there was, in fact, an actual hierarchy
that needed to be respected.

I ended up going back to my first design which was an N-tree. I guess I was so
caught up with solving cycle detection that it came at the expense of everything
else.

### Symbol Tables and Stacks

Worked on Symbol Tables today, the coursework said to use a stack, but I opted to
try a different method. I thought about it for a while and realized that I don't
need an explicit stack because the inheritance graph already lays out the
classes in the right order. 

So all that's left for me to do is to a. create a SymbolTable that can hold the
stuff, and then make sure all the relevant classes have their own SymbolTable.

But which classes are relevant? So looking through the Cool manual and my notes,

- Classes and their methods are global to the program. 
- Attributes are local to their class.
- Method parameters are local to the method.
- Identifiers declared in `let` and `case` expressions are local to the method
  they occur in.

So that gives me a grand total of 4 classes that I need to add Symbol Tables to:

- CoolProgram (global)
- CoolClass
- CoolFormal
- CoolMethod

The inheritance graph will act as a "stack" of sorts because any given class `N`
basically form a straight line from `Object` to `N`, as only single inheritance
is allowed.

```
Object: [IO, Int, String, Bool, A, B]
A: []
B: [C] 
C: [] 

So the chain for class B (and C) is:

Object -> B -> C;

And for A its:

Object -> A;
```

All I would need to do now is to add a method to the InheritanceGraph that
generates a linked list for any class `N` such that it contains all the 
`CoolClass` instances that form its inheritance chain. Later, when it's time
to evaluate expressions and such I can just follow the chain back to look up
identifiers.

### Weekly Check-in Aug 12 - Aug 19

- began construction of semantic analysis modules / components
- fixed numerous errors with parser / lexer. parser + lexer now halt on error
  instead of trying to recover.
- fixed annoying bug with string literals not being parsed correctly, causing
  entire portions of the program to be incorrect
- adjusted parser so that '};' is not consumed as a single token, but two
  separate ones.
- inheritance graph is now fully functional, with cycle detection mechanism in
  place.

### Cycle Detection

Turns out this is easier than I thought - given a valid adjacency list, simply
traverse depth-first, and keep track of all the nodes visited in some kind of
list. Check each node as you come across it, and if its present in the list you
have a cycle.

Self-cycles, i.e. `class A inherits A {};` can be checked when constructing
the graph, but will throw the same exception as the cycle detector.

### Inheritance Graph Design Notes

The first semantic analysis problem I decided to tackle was that of the
inheritance graph. Specifically I needed to verify that all the classes defined
in a COOL program follow the inheritance rules laid out in the manual:

- classes you're inheriting from must exist
- classes can only inherit from one above it in the class hierarchy
- inheritance cannot be cyclic
- only single inheritance is allowed
- the root of the inheritance graph is Object, and if no parent is specified in
  a class definition, then its parent is Object.
- you can inherit from built-in class IO, but not redefine it.
- you cannot inherit from, nor redefine, the built-in class String
- you cannot inherit from, nor redefine, the built-in class Int
- you cannot inherit from, nor redefine, the built-in class Bool

Given all these requirements it seemed like a directed graph, unweighted, was
the most appropriate data structure for the job. And the best way to implement
this directed graph was an adjacency list.

I didn't see it at first but the way to model a directed graph with an adjacency
list is to only put neighbors in one of the keys and not the other.

For example, given two class definitions:

```
class A {};
class B inherits A {};
```

The graph would be drawn out like so:

```
Object -> A -> B
```

And internally the hashmap would look something like:

```
Object: [A,]
A: [B,]
B: []
```

Note that while B is technically adjacent to A, it is not present in B's list.
This ensures that you can only travel one direction down the graph from any
given node.

### Syntax Errors vs Semantic Errors

I decided to start with the inheritance graph part of the semantic analysis
because it seemed like the easiest thing to do and I honestly don't know any
better at this point.

It's forced me to think hard about the kinds of errors that can occur during
compilation and how / where they should be handled.

Class identifiers being incorrect aren't semantic errors, they're syntax errors.

But classes inheriting from undefined classes or "invalid" classes* are
definitely semantic errors. Same with classes being defined twice.

At first blush they looked the same, but you've really got to look at the
problems to see the difference.

### Common Lexical Structures

Another nice section from the book `The Definitive ANTLR 4 Reference`, copied
here for posterity.

| Rule                    | Description                                                                                                                 |
|-------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| ('a'..'z' \| 'A'..'Z')+ | Match one or more upper / lowercase letters (for identifiers).                                                              |
| [a-zA-Z]+               | Same as above, but in a different notation.                                                                                 |
| ('0'..'9')+             | Matches one or more digits.                                                                                                 |
| [0-9]+                  | Same as above, but in a different notation.                                                                                 | 
| '"' .*? '"'             | For matching string literals - matches any character between two ".                                                         |
| '\\"' \| '\\\\'         | Matches a quote character, or two '\' characters. Used in conjunction with the above to match basically any string literal. |

### ANTLR Core Notation

I was looking for an ANTLR cheat sheet but couldn't find one, so I'm pulling
this from the book `The Definitive ANTLR 4 Reference`.

| Syntax                | Description                                 |
|-----------------------|---------------------------------------------|
| x                     | Match token, rule reference, or subrule `x` |
| x y ... z             | Match a sequence of rule elements.          |
| (...\|...\|...)       | Subrule with multiple alternatives.         |
| x?                    | Match `x` or skip it.                       |
| x*                    | Match x zero or more times.                 |
| x+                    | Match x one or more times.                  |
| r: ... ;              | Define rule `r`                             |
| r: ... \| ... \| ...; | Define rule `r` with multiple alternatives. |

### Switching to IntelliJ IDEA

So VSCodium with the Maven and Java plugins just would not install JUnit
properly, so I got fed up and switched to IntelliJ IDEA. I noticed a couple of
things:

I ticked a setting in the VSCode Java extension to dump .classpath and
.factorypath into the project root not knowing that this would cause the
whole folder to be discovered as an Eclipse project. I already have a `pom.xml`
file and am set on Maven, so this was a surprise to me.

I also had to mark the `./target/generated-sources/antlr4` folder as a generated
sources root to get the IDE's auto-import functionality to work correctly.
It would otherwise default to using the fully-qualified class name instead
of putting an import at the top of the file.

It's also worth noting that you shouldn't install ALL the ANTLR4 plugins (my
mistake) because they aren't compatible with one another and will cause the
IDE to crash on startup.

The ANTLR4 plugin has the ability to generate the parser and lexer code, but I
am going to keep using the ANTLR Maven Plugin, since I already have it working
and it's doing just fine.

### SEMICOLON Token + closing curly brackets

ANTLR seems to generate internal tokens based on the literals present in the
rules.

Given the rule:

```
coolClass:   CLASS TYPE (INHERITS TYPE)? '{' feature* '};';
```

There appears to be a token designated `T__2` in the globals, whose contents are
`};` when running in the debugger and this is causing certain expressions not to
parse correctly because what should be separate `}` and `;` end up being taken
as a single token.

The solution seems to be changing the rule so that the closing bracket and the
semicolon are two separate characters:

```
coolClass:   CLASS TYPE (INHERITS TYPE)? '{' feature* '}'';';
```

### Operator Precedence

In ANTLR4 operator precedence is defined by the order of alternative subrules
within a rule. This means that any language that explicitly defines operator
precedence can be modelled simply by ordering the subrules correctly

I noticed that re-organizing the rules to match the precedence specified in the
COOL manual (such as with the <-, @, and . operators), fixed some of the issues
I was having getting `case` statements to parse correctly.

Not sure if this was a fluke or not.
