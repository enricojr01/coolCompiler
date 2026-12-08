class B inherits A {};
class A {};
class C inherits A {};
class D inherits B {};

class Main {
	c: A <- case self of
		n : A => (new A);
	esac;

	main(): Int {
		0
	};
};
